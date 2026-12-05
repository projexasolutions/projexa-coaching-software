package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppSharedWebhookControllerTest {
    @Test void sharedVerificationReturnsOnlyThePlainTextChallenge() {
        WhatsAppSharedWebhookService service = mock(WhatsAppSharedWebhookService.class);
        WhatsAppSharedWebhookController controller = new WhatsAppSharedWebhookController(service);
        when(service.verifyChallenge("subscribe", "shared-token", "challenge")).thenReturn(true);

        var response = controller.verify("subscribe", "shared-token", "challenge");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.TEXT_PLAIN, response.getHeaders().getContentType());
        assertEquals("challenge", response.getBody());
        verify(service).verifyChallenge("subscribe", "shared-token", "challenge");
    }

    @Test void rejectsOversizedSharedCallbackBeforeProcessing() throws Exception {
        WhatsAppSharedWebhookService service = mock(WhatsAppSharedWebhookService.class);
        WhatsAppSharedWebhookController controller = new WhatsAppSharedWebhookController(service);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(new byte[256 * 1024 + 1]);

        var response = controller.receive("sha256=unused", request);

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test void returnsRetryAfterForPendingProviderMessageMapping() throws Exception {
        WhatsAppSharedWebhookService service = mock(WhatsAppSharedWebhookService.class);
        WhatsAppSharedWebhookController controller = new WhatsAppSharedWebhookController(service);
        byte[] body = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(body);
        when(service.process(eq("sha256=signature"), any(byte[].class)))
            .thenReturn(new WhatsAppWebhookService.ProcessingSummary(1, 0, 0, 0, 1, 0));

        var response = controller.receive("sha256=signature", request);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("30", response.getHeaders().getFirst("Retry-After"));
    }
}
