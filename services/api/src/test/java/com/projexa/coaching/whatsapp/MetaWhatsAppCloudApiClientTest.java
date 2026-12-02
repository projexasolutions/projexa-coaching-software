package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.Instant;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SuppressWarnings({"rawtypes","unchecked"})
class MetaWhatsAppCloudApiClientTest {
 @Test void requestUsesBearerTokenAndChecksReturnedId()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn("{\"id\":\"123456789\",\"display_phone_number\":\"+15550000000\",\"verified_name\":\"Test Institute\"}");doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.testConnection("123456789","test-token","v23.0");assertTrue(result.connected());assertEquals("+15550000000",result.verifiedPhoneNumber());ArgumentCaptor<HttpRequest> request=ArgumentCaptor.forClass(HttpRequest.class);verify(http).send(request.capture(),any(HttpResponse.BodyHandler.class));assertEquals("Bearer test-token",request.getValue().headers().firstValue("Authorization").orElseThrow());assertTrue(request.getValue().uri().toString().contains("v23.0/123456789"));
 }
 @Test void rejectsInsecureGraphBaseUrl(){assertThrows(IllegalArgumentException.class,()->new MetaWhatsAppCloudApiClient(mock(HttpClient.class),new ObjectMapper(),"http://graph.facebook.com"));}
 @Test void rejectsNonMetaGraphHostsAndUrlOverrides(){
  for(String base:new String[]{"https://attacker.example","https://graph.facebook.com.attacker.example","https://127.0.0.1","https://graph.facebook.com:8443","https://graph.facebook.com/proxy","https://graph.facebook.com?redirect=attacker"}){
   assertThrows(IllegalArgumentException.class,()->new MetaWhatsAppCloudApiClient(mock(HttpClient.class),new ObjectMapper(),base),base);
  }
 }
 @Test void invalidConnectionInputsAreRejectedWithoutHttpRequest(){
  HttpClient http=mock(HttpClient.class);var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");
  assertFalse(client.testConnection("bad-id","token","v23.0").connected());
  assertFalse(client.testConnection("123456789","token","latest").connected());
  assertFalse(client.listTemplates("987654321"," ","v23.0").successful());
  assertFalse(client.listTemplates("987654321","token","latest").successful());
  verifyNoInteractions(http);
 }
 @Test void differentPhoneIdIsRejected()throws Exception{HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn("{\"id\":\"999999999\"}");doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");assertFalse(client.testConnection("123456789","token","v23.0").connected());}
 @Test void templateSyncUsesWabaIdParsesComponentSlotsAndSanitizesExamples()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
  when(response.body()).thenReturn("{\"data\":[{\"id\":\"meta_123\",\"name\":\"fee_reminder\",\"language\":\"en\",\"category\":\"UTILITY\",\"status\":\"APPROVED\",\"last_updated_time\":\"2026-12-02T10:00:00+0000\",\"components\":[{\"type\":\"HEADER\",\"text\":\"Hi {{1}}\",\"example\":{\"header_text\":[\"sensitive sample\"]}},{\"type\":\"BODY\",\"text\":\"Balance {{1}} due {{2}} and {{1}}\"},{\"type\":\"BUTTONS\",\"buttons\":[{\"type\":\"URL\",\"text\":\"Pay\",\"url\":\"https://example.com/{{1}}\"}]}]}]}");
  doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.listTemplates("987654321","test-token","v23.0");assertTrue(result.successful());assertEquals(1,result.templates().size());var template=result.templates().get(0);assertEquals("fee_reminder",template.name());assertEquals("APPROVED",template.status());assertEquals(4,template.variableCount());assertEquals(Instant.parse("2026-12-02T10:00:00Z"),template.lastUpdatedAt());JsonNode components=new ObjectMapper().readTree(template.componentsJson());assertEquals(3,components.size());assertFalse(template.componentsJson().contains("sensitive sample"));assertTrue(template.componentsJson().contains("HEADER"));assertTrue(template.componentsJson().contains("https://example.com/{{1}}"));
  ArgumentCaptor<HttpRequest> request=ArgumentCaptor.forClass(HttpRequest.class);verify(http).send(request.capture(),any(HttpResponse.BodyHandler.class));assertTrue(request.getValue().uri().toString().contains("v23.0/987654321/message_templates"));assertTrue(request.getValue().uri().toString().contains("last_updated_time"));assertEquals("Bearer test-token",request.getValue().headers().firstValue("Authorization").orElseThrow());
 }
 @Test void templateSyncFollowsCursorAndFailsClosedOnProviderError()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse first=mock(HttpResponse.class),second=mock(HttpResponse.class),failed=mock(HttpResponse.class);when(first.statusCode()).thenReturn(200);when(first.body()).thenReturn("{\"data\":[{\"id\":\"1\",\"name\":\"one\",\"language\":\"en\",\"category\":\"UTILITY\",\"status\":\"APPROVED\",\"components\":[{\"type\":\"BODY\",\"text\":\"Hello student\"}]}],\"paging\":{\"cursors\":{\"after\":\"cursor/next\"}}}");when(second.statusCode()).thenReturn(200);when(second.body()).thenReturn("{\"data\":[{\"id\":\"2\",\"name\":\"two\",\"language\":\"hi\",\"category\":\"MARKETING\",\"status\":\"PENDING\",\"components\":[{\"type\":\"BODY\",\"text\":\"Hello student\"}]}]}");when(failed.statusCode()).thenReturn(403);when(failed.body()).thenReturn("{}");doReturn(first).doReturn(second).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.listTemplates("987654321","token","v23.0");assertTrue(result.successful());assertEquals(2,result.templates().size());assertTrue(result.templates().get(1).componentsJson().contains("Hello student"));ArgumentCaptor<HttpRequest> requests=ArgumentCaptor.forClass(HttpRequest.class);verify(http,times(2)).send(requests.capture(),any(HttpResponse.BodyHandler.class));assertTrue(requests.getAllValues().get(1).uri().toString().contains("after=cursor%2Fnext"));doReturn(failed).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));assertFalse(client.listTemplates("987654321","token","v23.0").successful());
 }
 @Test void invalidVariableIndexFailsTemplateSyncClosed() throws Exception {
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
  when(response.body()).thenReturn("""
   {"data":[{"id":"meta_1","name":"invalid_index","language":"en","category":"UTILITY","status":"APPROVED","components":[{"type":"BODY","text":"Value {{21}}"}]}]}
   """);
  doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");assertFalse(client.listTemplates("987654321","token","v23.0").successful());
 }
 @Test void unsupportedDynamicComponentsFailTemplateSyncClosed() throws Exception {
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
  when(response.body()).thenReturn("""
   {"data":[{"id":"meta_2","name":"footer_variable","language":"en","category":"UTILITY","status":"APPROVED","components":[{"type":"FOOTER","text":"Unsupported {{1}}"}]}]}
   """);
  doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");assertFalse(client.listTemplates("987654321","token","v23.0").successful());
 }
 @Test void emptyTemplateComponentsFailSyncClosed()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
  when(response.body()).thenReturn("{\"data\":[{\"id\":\"meta_1\",\"name\":\"missing_body\",\"language\":\"en\",\"category\":\"UTILITY\",\"status\":\"APPROVED\",\"components\":[]}]}");
  doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
  var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");
  assertFalse(client.listTemplates("987654321","token","v23.0").successful());
 }
 @Test void missingComponentsFieldFailsSyncClosed()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
  when(response.body()).thenReturn("{\"data\":[{\"id\":\"meta_2\",\"name\":\"missing_components\",\"language\":\"en\",\"category\":\"UTILITY\",\"status\":\"APPROVED\"}]}");
  doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
  var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");
  assertFalse(client.listTemplates("987654321","token","v23.0").successful());
 }
 @Test void invalidWabaIdRejectedWithoutHttpRequest(){HttpClient http=mock(HttpClient.class);var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");assertFalse(client.listTemplates("bad-id","token","v23.0").successful());verifyNoInteractions(http);}

 @Test void templateSendBuildsCloudApiRequestAndReturnsProviderMessageId()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn("{\"messages\":[{\"id\":\"wamid.test123\"}]}");doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
  var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");JsonNode components=new ObjectMapper().readTree("[{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"Asha\"}]}]");
  var result=client.sendTemplate("123456789","test-token","v23.0","+919876543210","fee_reminder","en",components);assertTrue(result.successful());assertEquals("wamid.test123",result.providerMessageId());assertFalse(result.ambiguous());ArgumentCaptor<HttpRequest> request=ArgumentCaptor.forClass(HttpRequest.class);verify(http).send(request.capture(),any(HttpResponse.BodyHandler.class));assertEquals("POST",request.getValue().method());assertTrue(request.getValue().uri().toString().endsWith("v23.0/123456789/messages"));assertEquals("Bearer test-token",request.getValue().headers().firstValue("Authorization").orElseThrow());assertEquals("application/json",request.getValue().headers().firstValue("Content-Type").orElseThrow());
 }
 @Test void explicitRateLimitResponseIsRetryableButNotAmbiguous()throws Exception{
  HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(429);when(response.body()).thenReturn("{\"error\":{\"code\":130429}}");doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.sendTemplate("123456789","token","v23.0","+919876543210","fee_reminder","en",new ObjectMapper().createArrayNode());assertFalse(result.successful());assertTrue(result.retryable());assertFalse(result.ambiguous());assertEquals("130429",result.errorCode());
 }
 @Test void transportErrorIsAmbiguousAndNotAutomaticallyRetryable()throws Exception{
  HttpClient http=mock(HttpClient.class);doThrow(new java.io.IOException("timeout")).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.sendTemplate("123456789","token","v23.0","+919876543210","fee_reminder","en",new ObjectMapper().createArrayNode());assertFalse(result.successful());assertTrue(result.ambiguous());assertFalse(result.retryable());
 }
 @Test void invalidSendRequestDoesNotCallProvider() {
  HttpClient http=mock(HttpClient.class);var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.sendTemplate("123456789","token","v23.0","bad-number","fee_reminder","en",new ObjectMapper().createArrayNode());assertFalse(result.successful());assertFalse(result.ambiguous());verifyNoInteractions(http);
 }
}
