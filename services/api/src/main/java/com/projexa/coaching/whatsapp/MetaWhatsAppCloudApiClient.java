package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
@Component
public class MetaWhatsAppCloudApiClient implements MetaWhatsAppCloudApi {
    private static final int PAGE_LIMIT = 100, MAX_PAGES = 5;
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\d+\\}\\}");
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
    private ProviderTemplate parseTemplate(JsonNode item){
        return new ProviderTemplate(item.path("id").asText(null),item.path("name").asText(null),item.path("language").asText(null),
            item.path("category").asText(null),item.path("status").asText(null),countVariables(item.path("components")));
    }
    private int countVariables(JsonNode components){
        int count=0;if(!components.isArray())return count;
        for(JsonNode component:components){count+=countVariableOccurrences(component.path("text").asText(""));count+=countVariableOccurrences(component.path("url").asText(""));
            if(component.path("buttons").isArray())for(JsonNode button:component.path("buttons")){count+=countVariableOccurrences(button.path("text").asText(""));count+=countVariableOccurrences(button.path("url").asText(""));}}
        return count;
    }
    private int countVariableOccurrences(String text){Matcher matcher=VARIABLE.matcher(text);int count=0;while(matcher.find())count++;return count;}
    private JsonNode request(URI uri,String token)throws Exception{
        HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token).header("Accept","application/json").GET().build();
        HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());if(response.statusCode()<200||response.statusCode()>=300)return null;return mapper.readTree(response.body());
    }
}
