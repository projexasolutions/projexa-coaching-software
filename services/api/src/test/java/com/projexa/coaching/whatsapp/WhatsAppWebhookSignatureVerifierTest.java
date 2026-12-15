package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class WhatsAppWebhookSignatureVerifierTest {
    private String sign(byte[] body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }

    @Test void acceptsExactMetaHmacSignature() throws Exception {
        byte[] body = "{\"object\":\"whatsapp_business_account\"}".getBytes(StandardCharsets.UTF_8);
        assertTrue(WhatsAppWebhookSignatureVerifier.isValid(body, sign(body, "test-app-secret"), "test-app-secret"));
    }

    @Test void rejectsModifiedBodyAndWrongSecret() throws Exception {
        byte[] body = "{\"entry\":[]}".getBytes(StandardCharsets.UTF_8);
        String signature = sign(body, "test-app-secret");
        assertFalse(WhatsAppWebhookSignatureVerifier.isValid(
            "{\"entry\":[1]}".getBytes(StandardCharsets.UTF_8), signature, "test-app-secret"));
        assertFalse(WhatsAppWebhookSignatureVerifier.isValid(body, signature, "another-app-secret"));
    }

    @Test void rejectsMalformedOrMissingSignature() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        assertFalse(WhatsAppWebhookSignatureVerifier.isValid(body, null, "test-app-secret"));
        assertFalse(WhatsAppWebhookSignatureVerifier.isValid(body, "sha1=abcd", "test-app-secret"));
        assertFalse(WhatsAppWebhookSignatureVerifier.isValid(body, "sha256=xyz", "test-app-secret"));
        assertFalse(WhatsAppWebhookSignatureVerifier.isValid(body, "sha256=" + "0".repeat(64), ""));
    }
}
