package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
@Component
public class MetaWhatsAppCloudApiClient implements MetaWhatsAppCloudApi {
    private static final int PAGE_LIMIT = 100, MAX_PAGES = 5, MAX_COMPONENTS = 10, MAX_BUTTONS = 10, MAX_COMPONENT_JSON = 16_384;
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{([0-9]+)\\}\\}");
    private final HttpClient http; private final ObjectMapper mapper; private final String graphBaseUrl;
    @Autowired
    public MetaWhatsAppCloudApiClient(@Value("$"+"{app.whatsapp.graph-base-url:https://graph.facebook.com}") String base) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), new ObjectMapper(), base);
    }
    MetaWhatsAppCloudApiClient(HttpClient http, ObjectMapper mapper, String base) {
        if(base==null||base.isBlank())throw new IllegalArgumentException("Meta Graph API base URL is required.");
        URI parsed=URI.create(base);
        String path=parsed.getRawPath();
        boolean officialHost="graph.facebook.com".equalsIgnoreCase(parsed.getHost());
        boolean standardPort=parsed.getPort()==-1||parsed.getPort()==443;
        boolean cleanPath=path==null||path.isEmpty()||"/".equals(path);
        if(!"https".equalsIgnoreCase(parsed.getScheme())||!officialHost||parsed.getUserInfo()!=null
                ||!standardPort||!cleanPath||parsed.getRawQuery()!=null||parsed.getRawFragment()!=null)
            throw new IllegalArgumentException("Meta Graph API base URL must use the official HTTPS Graph API host.");
        this.http=http;this.mapper=mapper;this.graphBaseUrl=base;
    }
    @Override public ConnectionResult testConnection(String phoneId,String token,String version) {
        if(phoneId==null||!phoneId.matches("[0-9]{5,32}")||token==null||token.isBlank()||!validVersion(version))
            return ConnectionResult.failure("Meta connection settings are invalid.");
        try {
            URI uri=URI.create(graphBaseUrl.replaceAll("/+$","")+"/"+version+"/"+phoneId+"?fields=id,display_phone_number,verified_name");
            JsonNode body=request(uri,token);
            if(body==null||!phoneId.equals(body.path("id").asText()))return ConnectionResult.failure("Meta returned a different phone-number ID.");
            return ConnectionResult.success(body.path("display_phone_number").asText(null),body.path("verified_name").asText(null));
        } catch(InterruptedException ex){Thread.currentThread().interrupt();return ConnectionResult.failure("Meta connection check was interrupted.");}
        catch(Exception ex){return ConnectionResult.failure("Meta connection check failed.");}
    }
    @Override public SendResult sendTemplate(String phoneId,String token,String version,String recipient,
                                             String templateName,String language,JsonNode components) {
        if(phoneId==null||!phoneId.matches("[0-9]{5,32}")||token==null||token.isBlank()
                ||version==null||!version.matches("v[0-9]{1,3}\\.[0-9]{1,2}")
                ||recipient==null||!recipient.matches("^\\+[1-9][0-9]{7,14}$")
                ||templateName==null||!templateName.matches("^[a-z0-9_]{1,128}$")
                ||language==null||!language.matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")
                ||components==null||!components.isArray()||components.size()>MAX_COMPONENTS) {
            return SendResult.failure("Meta template send request is invalid.",false,false,null);
        }
        ObjectNode payload=mapper.createObjectNode();
        payload.put("messaging_product","whatsapp");
        payload.put("to",recipient);
        payload.put("type","template");
        ObjectNode template=mapper.createObjectNode();
        template.put("name",templateName);
        ObjectNode locale=mapper.createObjectNode();
        locale.put("code",language);
        template.set("language",locale);
        ArrayNode safeComponents=mapper.createArrayNode();
        for(JsonNode component:components)safeComponents.add(component.deepCopy());
        template.set("components",safeComponents);
        payload.set("template",template);

        String json;
        HttpRequest request;
        try {
            json=mapper.writeValueAsString(payload);
            if(json.getBytes(StandardCharsets.UTF_8).length>MAX_COMPONENT_JSON+2048)
                return SendResult.failure("Meta template send payload exceeds the supported limit.",false,false,null);
            URI uri=URI.create(graphBaseUrl.replaceAll("/+$","")+"/"+version+"/"+phoneId+"/messages");
            request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .header("Authorization","Bearer "+token).header("Accept","application/json")
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json,StandardCharsets.UTF_8)).build();
        } catch(Exception invalidRequest) {
            return SendResult.failure("Meta template send request could not be prepared.",false,false,null);
        }
        HttpResponse<String> response;
        try {
            response=http.send(request,HttpResponse.BodyHandlers.ofString());
        } catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
            return SendResult.failure("Meta template send was interrupted.",false,true,null);
        } catch(java.io.IOException ex) {
            return SendResult.failure("Meta template send outcome is ambiguous after a transport error.",false,true,null);
        } catch(Exception ex) {
            return SendResult.failure("Meta template send outcome is ambiguous after a transport error.",false,true,null);
        }
        int status=response.statusCode();
        if(status>=200&&status<300) {
            try {
                JsonNode body=mapper.readTree(response.body());
                JsonNode messages=body.path("messages");
                String id=messages.isArray()&&!messages.isEmpty()?messages.get(0).path("id").asText(null):null;
                if(id==null||id.isBlank()||id.length()>128)
                    return SendResult.failure("Meta accepted a request without a usable message ID.",false,true,null);
                return SendResult.success(id);
            } catch(Exception invalidResponse) {
                return SendResult.failure("Meta template send response could not be confirmed.",false,true,null);
            }
        }
        String code=null;
        try {
            JsonNode error=mapper.readTree(response.body()).path("error").path("code");
            if(error.isNumber()||error.isTextual())code=error.asText();
        } catch(Exception ignored) {}
        boolean retryable=status==429||status>=500&&status<=599;
        return SendResult.failure("Meta template send failed with HTTP "+status+".",retryable,false,code);
    }

    @Override public TemplateSyncResult listTemplates(String wabaId,String token,String version) {
        if(wabaId==null||!wabaId.matches("[0-9]{5,32}")||token==null||token.isBlank()||!validVersion(version))
            return TemplateSyncResult.failure("WhatsApp Business Account or Graph API settings are invalid.");
        List<ProviderTemplate> templates=new ArrayList<>();String cursor=null;
        try {
            for(int page=0;page<MAX_PAGES;page++){
                String url=graphBaseUrl.replaceAll("/+$","")+"/"+version+"/"+wabaId+"/message_templates?fields=id,name,status,category,language,components,last_updated_time&limit="+PAGE_LIMIT;
                if(cursor!=null)url+="&after="+URLEncoder.encode(cursor,StandardCharsets.UTF_8);
                JsonNode body=request(URI.create(url),token);
                if(body==null||!body.path("data").isArray())return TemplateSyncResult.failure("Meta returned an invalid template-list response.");
                for(JsonNode item:body.path("data")){templates.add(parseTemplate(item));if(templates.size()>PAGE_LIMIT*MAX_PAGES)return TemplateSyncResult.failure("Meta template sync exceeded the supported size limit.");}
                JsonNode after=body.path("paging").path("cursors").path("after");cursor=after.isTextual()&&!after.asText().isBlank()?after.asText():null;
                if(cursor==null)return TemplateSyncResult.success(templates);
            }
            return TemplateSyncResult.failure("Meta template sync exceeded the supported page limit.");
        } catch(InterruptedException ex){Thread.currentThread().interrupt();return TemplateSyncResult.failure("Meta template sync was interrupted.");}
        catch(Exception ex){return TemplateSyncResult.failure("Meta template sync failed.");}
    }
    private ProviderTemplate parseTemplate(JsonNode item)throws Exception {
        JsonNode components=item.path("components");
        String safeComponents=sanitizeComponents(components);
        return new ProviderTemplate(item.path("id").asText(null),item.path("name").asText(null),item.path("language").asText(null),
            item.path("category").asText(null),item.path("status").asText(null),countVariableSlots(components),safeComponents,
            parseProviderTimestamp(item.path("last_updated_time")));
    }
    private java.time.Instant parseProviderTimestamp(JsonNode value) {
        if (!value.isTextual() || value.asText().isBlank()) return null;
        String raw = value.asText().trim();
        try { return java.time.Instant.parse(raw); } catch (Exception ignored) {}
        try {
            String normalized = raw.replaceFirst("([+-][0-9]{2})([0-9]{2})$", "$1:$2");
            return java.time.OffsetDateTime.parse(normalized).toInstant();
        } catch (Exception ignored) { return null; }
    }
    private String sanitizeComponents(JsonNode components)throws Exception {
        if(!components.isArray()||components.isEmpty())
            throw new IllegalArgumentException("Meta template components are missing.");
        if(components.size()>MAX_COMPONENTS)throw new IllegalArgumentException("Meta template has too many components.");
        ArrayNode safe=mapper.createArrayNode();
        boolean bodyFound=false;
        for(JsonNode source:components){
            ObjectNode component=mapper.createObjectNode();
            String type=source.path("type").asText("").toUpperCase();
            if(type.isBlank()||type.length()>32)throw new IllegalArgumentException("Meta template component type is invalid.");
            if("BODY".equals(type)){
                if(bodyFound||!source.path("text").isTextual()||source.path("text").asText().isBlank())
                    throw new IllegalArgumentException("Meta template body component is missing or invalid.");
                bodyFound=true;
            }
            component.put("type",type);
            copyBoundedText(source,component,"format",32);
            copyBoundedText(source,component,"text",4096);
            if(source.path("buttons").isArray()){
                if(source.path("buttons").size()>MAX_BUTTONS)throw new IllegalArgumentException("Meta template has too many buttons.");
                ArrayNode buttons=mapper.createArrayNode();
                for(JsonNode buttonSource:source.path("buttons")){
                    ObjectNode button=mapper.createObjectNode();
                    copyBoundedText(buttonSource,button,"type",32);
                    copyBoundedText(buttonSource,button,"text",1024);
                    copyBoundedText(buttonSource,button,"url",2048);
                    copyBoundedText(buttonSource,button,"phone_number",32);
                    buttons.add(button);
                }
                component.set("buttons",buttons);
            }
            safe.add(component);
        }
        if(!bodyFound)throw new IllegalArgumentException("Meta template body component is missing.");
        String json=mapper.writeValueAsString(safe);
        if(json.getBytes(StandardCharsets.UTF_8).length>MAX_COMPONENT_JSON)throw new IllegalArgumentException("Meta template component metadata is too large.");
        return json;
    }
    private void copyBoundedText(JsonNode source,ObjectNode target,String field,int max){
        JsonNode value=source.path(field);
        if(value.isTextual()){
            String text=value.asText();
            if(text.length()>max)throw new IllegalArgumentException("Meta template component text exceeds the supported limit.");
            target.put(field,text);
        }
    }
    private int countVariableSlots(JsonNode components){
        Set<String> slots=new TreeSet<>();
        if(!components.isArray())return 0;
        for(JsonNode component:components){
            String type=component.path("type").asText("").toUpperCase();
            if(("BODY".equals(type)||"HEADER".equals(type))&&component.path("text").isTextual()){
                addSlots(slots,type,component.path("text").asText());
            } else if("BUTTONS".equals(type)&&component.path("buttons").isArray()){
                int index=0;
                for(JsonNode button:component.path("buttons")){
                    if(hasVariables(button.path("text").asText("")))throw new IllegalArgumentException("Dynamic button text is unsupported.");
                    if("URL".equalsIgnoreCase(button.path("type").asText())&&button.path("url").isTextual()){
                        Matcher matcher=VARIABLE.matcher(button.path("url").asText());
                        while(matcher.find()){
                            int variableIndex=validateVariableIndex(matcher.group(1));
                            slots.add("BUTTON_"+index+"_URL_"+variableIndex);
                            if(slots.size()>20)throw new IllegalArgumentException("Meta template has too many variable slots.");
                        }
                    }
                    index++;
                }
            }
        }
        for(JsonNode component:components){
            String type=component.path("type").asText("").toUpperCase();
            if(!"BODY".equals(type)&&!"HEADER".equals(type)&&!"BUTTONS".equals(type)&&hasVariables(component.path("text").asText("")))throw new IllegalArgumentException("Dynamic variables in unsupported template components are rejected.");
        }
        if(slots.size()>20)throw new IllegalArgumentException("Meta template has too many variable slots.");
        return slots.size();
    }
    private boolean hasVariables(String text){return text!=null&&VARIABLE.matcher(text).find();}
    private int validateVariableIndex(String raw){
        if(raw==null||raw.length()>2)throw new IllegalArgumentException("Meta template variable index is unsupported.");
        int index=Integer.parseInt(raw);
        if(index<1||index>20||!Integer.toString(index).equals(raw))throw new IllegalArgumentException("Meta template variable index is unsupported.");
        return index;
    }
    private void addSlots(Set<String> slots,String prefix,String text){
        Matcher matcher=VARIABLE.matcher(text);
        while(matcher.find()){
            slots.add(prefix+"_"+validateVariableIndex(matcher.group(1)));
            if(slots.size()>20)throw new IllegalArgumentException("Meta template has too many variable slots.");
        }
    }
    private boolean validVersion(String version){return version!=null&&version.matches("v[0-9]{1,3}\\.[0-9]{1,2}");}
    private JsonNode request(URI uri,String token)throws Exception{
        HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token).header("Accept","application/json").GET().build();
        HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());if(response.statusCode()<200||response.statusCode()>=300)return null;return mapper.readTree(response.body());
    }
}
