package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SuppressWarnings({"rawtypes","unchecked"})
class MetaWhatsAppCloudApiClientTest {
 @Test void requestUsesBearerTokenAndChecksReturnedId()throws Exception{HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn("{\"id\":\"123456789\",\"display_phone_number\":\"+15550000000\",\"verified_name\":\"Test Institute\"}");doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");var result=client.testConnection("123456789","test-token","v23.0");assertTrue(result.connected());assertEquals("+15550000000",result.verifiedPhoneNumber());ArgumentCaptor<HttpRequest> request=ArgumentCaptor.forClass(HttpRequest.class);verify(http).send(request.capture(),any(HttpResponse.BodyHandler.class));assertEquals("Bearer test-token",request.getValue().headers().firstValue("Authorization").orElseThrow());assertTrue(request.getValue().uri().toString().contains("v23.0/123456789"));}
 @Test void rejectsInsecureGraphBaseUrl(){assertThrows(IllegalArgumentException.class,()->new MetaWhatsAppCloudApiClient(mock(HttpClient.class),new ObjectMapper(),"http://graph.facebook.com"));}
 @Test void differentPhoneIdIsRejected()throws Exception{HttpClient http=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn("{\"id\":\"999999999\"}");doReturn(response).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));var client=new MetaWhatsAppCloudApiClient(http,new ObjectMapper(),"https://graph.facebook.com");assertFalse(client.testConnection("123456789","token","v23.0").connected());}
}
