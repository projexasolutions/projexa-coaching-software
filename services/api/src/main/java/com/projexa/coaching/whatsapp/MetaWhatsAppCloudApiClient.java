package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
@Component
public class MetaWhatsAppCloudApiClient implements MetaWhatsAppCloudApi {
 private final HttpClient http;private final ObjectMapper mapper;private final String graphBaseUrl;
 public MetaWhatsAppCloudApiClient(@Value("${app.whatsapp.graph-base-url:https://graph.facebook.com}") String base){
  this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),new ObjectMapper(),base);
 }
 MetaWhatsAppCloudApiClient(HttpClient http,ObjectMapper mapper,String base){URI parsed=URI.create(base);if(!"https".equalsIgnoreCase(parsed.getScheme())||parsed.getHost()==null||parsed.getUserInfo()!=null)throw new IllegalArgumentException("Meta Graph API base URL must be HTTPS.");this.http=http;this.mapper=mapper;this.graphBaseUrl=base;}
 public ConnectionResult testConnection(String phoneId,String token,String version){
  try{URI uri=URI.create(graphBaseUrl.replaceAll("/+$","")+"/"+version+"/"+phoneId+"?fields=id,display_phone_number,verified_name");
   HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token).header("Accept","application/json").GET().build();
   HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()<200||response.statusCode()>=300)return ConnectionResult.failure("Meta rejected the connection check.");
   JsonNode body=mapper.readTree(response.body());if(!phoneId.equals(body.path("id").asText()))return ConnectionResult.failure("Meta returned a different phone-number ID.");
   return ConnectionResult.success(body.path("display_phone_number").asText(null),body.path("verified_name").asText(null));
  }catch(InterruptedException ex){Thread.currentThread().interrupt();return ConnectionResult.failure("Meta connection check was interrupted.");}
  catch(Exception ex){return ConnectionResult.failure("Meta connection check failed.");}
 }
}
