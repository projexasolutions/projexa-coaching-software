package com.projexa.coaching.whatsapp;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

final class WhatsAppWebhookSignatureVerifier {
    private WhatsAppWebhookSignatureVerifier() {}

    static boolean isValid(byte[] body, String signatureHeader, String appSecret) {
        if (body == null || body.length == 0 || signatureHeader == null
                || appSecret == null || appSecret.isBlank()
                || !signatureHeader.startsWith("sha256=")) {
            return false;
        }
        String suppliedHex = signatureHeader.substring("sha256=".length());
        if (!suppliedHex.matches("[0-9a-fA-F]{64}")) return false;
        try {
            byte[] supplied = HexFormat.of().parseHex(suppliedHex);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(body);
            return MessageDigest.isEqual(expected, supplied);
        } catch (Exception invalidSignature) {
            return false;
        }
    }
}
