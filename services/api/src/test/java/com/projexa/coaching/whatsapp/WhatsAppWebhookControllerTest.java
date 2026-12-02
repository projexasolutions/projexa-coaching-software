package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppWebhookControllerTest {
    @Test void verificationReturnsOnlyThePlainTextChallenge() {
        WhatsAppWebhookService service = mock(WhatsAppWebhookService.class);
        WhatsAppWebhookController controller = new WhatsAppWebhookController(service);
        UUID tenant = UUID.randomUUID();
        when(service.verifyChallenge(tenant, "subscribe", "verify-token", "challenge-value")).thenReturn(true);

        var response = controller.verify(tenant, "subscribe", "verify-token", "challenge-value");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.TEXT_PLAIN, response.getHeaders().getContentType());
        assertEquals("challenge-value", response.getBody());
        verify(service).verifyChallenge(tenant, "subscribe", "verify-token", "challenge-value");
    }

    @Test void rejectsOversizedBodyBeforeCallingWebhookService() throws Exception {
        WhatsAppWebhookService service = mock(WhatsAppWebhookService.class);
        WhatsAppWebhookController controller = new WhatsAppWebhookController(service);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(new byte[256 * 1024 + 1]);

        var response = controller.receive(UUID.randomUUID(), "sha256=unused", request);

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test void returnsRetryAfterWhenProviderMessageIdHasNotCommittedYet() throws Exception {
        WhatsAppWebhookService service = mock(WhatsAppWebhookService.class);
        WhatsAppWebhookController controller = new WhatsAppWebhookController(service);
        UUID tenant = UUID.randomUUID();
        byte[] body = "{\"object\":\"whatsapp_business_account\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(body);
        when(service.process(eq(tenant), eq("sha256=signature"), any(byte[].class)))
            .thenReturn(new WhatsAppWebhookService.ProcessingSummary(1, 0, 0, 0, 1, 0));

        var response = controller.receive(tenant, "sha256=signature", request);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("30", response.getHeaders().getFirst("Retry-After"));
        assertEquals(1, response.getBody().pending());
    }

    @Test void acknowledgesProcessedWebhookStatus() throws Exception {
        WhatsAppWebhookService service = mock(WhatsAppWebhookService.class);
        WhatsAppWebhookController controller = new WhatsAppWebhookController(service);
        UUID tenant = UUID.randomUUID();
        byte[] body = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(body);
        when(service.process(eq(tenant), eq("sha256=signature"), any(byte[].class)))
            .thenReturn(new WhatsAppWebhookService.ProcessingSummary(1, 0, 1, 0, 0, 0));

        var response = controller.receive(tenant, "sha256=signature", request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1, response.getBody().applied());
    }
}
