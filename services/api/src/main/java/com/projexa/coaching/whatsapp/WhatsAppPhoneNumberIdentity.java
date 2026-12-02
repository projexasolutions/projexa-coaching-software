package com.projexa.coaching.whatsapp;

import java.util.regex.Pattern;

public final class WhatsAppPhoneNumberIdentity {
    private static final Pattern DISPLAY_PHONE = Pattern.compile("^[+]?[0-9() .-]{7,31}$");
    private static final Pattern DIGITS = Pattern.compile("^[0-9]{7,15}$");

    private WhatsAppPhoneNumberIdentity() {}

    public static String normalizeDisplayPhone(String value) {
        if (value == null) return null;
        String candidate = value.trim();
        if (candidate.isEmpty() || !DISPLAY_PHONE.matcher(candidate).matches()) return null;
        String digits = candidate.replaceAll("[^0-9]", "");
        return DIGITS.matcher(digits).matches() ? digits : null;
    }
}
