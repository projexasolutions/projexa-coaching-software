package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
    public MetaWhatsAppCloudApiClient(@Value("$"+"{app.whatsapp.graph-base-url:https://graph.facebook.com}") String base) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), new ObjectMapper(), base);
    }
    MetaWhatsAppCloudApiClient(HttpClient http, ObjectMapper mapper, String base) {
        URI parsed=URI.create(base);
        if(!"https".equalsIgnoreCase(parsed.getScheme())||parsed.getHost()==null||parsed.getUserInfo()!=null)throw new IllegalArgumentException("Meta Graph API base URL must be HTTPS.");
        this.http=http;this.mapper=mapper;this.graphBaseUrl=base;
    }
    @Override public ConnectionResult testConnection(String phoneId,String token,String version) {
        try {
            URI uri=URI.create(graphBaseUrl.replaceAll("/+$","")+"/"+version+"/"+phoneId+"?fields=id,display_phone_number,verified_name");
            JsonNode body=request(uri,token);
            if(body==null||!phoneId.equals(body.path("id").asText()))return ConnectionResult.failure("Meta returned a different phone-number ID.");
            return ConnectionResult.success(body.path("display_phone_number").asText(null),body.path("verified_name").asText(null));
        } catch(InterruptedException ex){Thread.currentThread().interrupt();return ConnectionResult.failure("Meta connection check was interrupted.");}
        catch(Exception ex){return ConnectionResult.failure("Meta connection check failed.");}
    }
    @Override public TemplateSyncResult listTemplates(String wabaId,String token,String version) {
        if(wabaId==null||!wabaId.matches("[0-9]{5,32}"))return TemplateSyncResult.failure("WhatsApp Business Account ID is invalid.");
        List<ProviderTemplate> templates=new ArrayList<>();String cursor=null;
        try {
            for(int page=0;page<MAX_PAGES;page++){
                String url=graphBaseUrl.replaceAll("/+$","")+"/"+version+"/"+wabaId+"/message_templates?fields=id,name,status,category,language,components&limit="+PAGE_LIMIT;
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
            item.path("category").asText(null),item.path("status").asText(null),countVariableSlots(components),safeComponents);
    }
    private String sanitizeComponents(JsonNode components)throws Exception {
        if(!components.isArray())return "[]";
        if(components.size()>MAX_COMPONENTS)throw new IllegalArgumentException("Meta template has too many components.");
        ArrayNode safe=mapper.createArrayNode();
        for(JsonNode source:components){
            ObjectNode component=mapper.createObjectNode();
            String type=source.path("type").asText("").toUpperCase();
            if(type.isBlank()||type.length()>32)throw new IllegalArgumentException("Meta template component type is invalid.");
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
    private JsonNode request(URI uri,String token)throws Exception{
        HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token).header("Accept","application/json").GET().build();
        HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());if(response.statusCode()<200||response.statusCode()>=300)return null;return mapper.readTree(response.body());
    }
}
