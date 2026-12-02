package com.projexa.coaching.whatsapp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

public final class WhatsAppPhoneNumberIdentity {
    private static final Pattern DISPLAY_PHONE = Pattern.compile("^[+0-9() .-]{7,32}$");
    private static final Pattern DIGITS = Pattern.compile("^[0-9]{7,15}$");

    private WhatsAppPhoneNumberIdentity() {}

    public static String normalizeDisplayPhone(String value) {
        if (value == null) return null;
        String candidate = value.trim();
        if (candidate.isEmpty() || !DISPLAY_PHONE.matcher(candidate).matches()) return null;
        String digits = candidate.replaceAll("[^0-9]", "");
        return DIGITS.matcher(digits).matches() ? digits : null;
    }

    public static String fingerprint(UUID tenantId, String normalizedDigits) {
        if (tenantId == null || normalizedDigits == null || !DIGITS.matcher(normalizedDigits).matches()) {
            throw new IllegalArgumentException("A tenant and normalized display phone are required.");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest((tenantId + "\n" + normalizedDigits).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable.", unavailable);
        }
    }
}
