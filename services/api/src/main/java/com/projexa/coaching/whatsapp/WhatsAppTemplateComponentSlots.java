package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the provider component slots used by approved WhatsApp templates. */
final class WhatsAppTemplateComponentSlots {
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{([1-9][0-9]{0,1})\\}\\}");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WhatsAppTemplateComponentSlots() {}

    static List<String> parse(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isArray()) throw new IllegalArgumentException("Template component metadata must be an array.");
            LinkedHashSet<String> slots = new LinkedHashSet<>();
            for (JsonNode component : root) {
                String type = component.path("type").asText("").toUpperCase();
                LinkedHashSet<String> local = new LinkedHashSet<>();
                if (("BODY".equals(type) || "HEADER".equals(type)) && component.path("text").isTextual()) {
                    addTextSlots(local, type, component.path("text").asText());
                } else if ("BUTTONS".equals(type) && component.path("buttons").isArray()) {
                    int buttonIndex = 0;
                    for (JsonNode button : component.path("buttons")) {
                        if (hasVariables(button.path("text").asText(""))) {
                            throw new IllegalArgumentException("Dynamic button text is unsupported.");
                        }
                        if ("URL".equalsIgnoreCase(button.path("type").asText("")) && button.path("url").isTextual()) {
                            Matcher matcher = VARIABLE.matcher(button.path("url").asText());
                            while (matcher.find()) local.add("BUTTON_" + buttonIndex + "_URL_" + validateIndex(matcher.group(1)));
                        }
                        buttonIndex++;
                    }
                } else if (hasVariables(component.path("text").asText(""))) {
                    throw new IllegalArgumentException("Variables in unsupported components are rejected.");
                }
                for (String slot : local) {
                    if (!slots.add(slot)) throw new IllegalArgumentException("Template component metadata contains ambiguous variable slots.");
                    if (slots.size() > 20) throw new IllegalArgumentException("Template variable slots are limited to 20.");
                }
            }
            return List.copyOf(slots);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Template component metadata is invalid.", ex);
        }
    }

    private static void addTextSlots(Set<String> slots, String prefix, String text) {
        Matcher matcher = VARIABLE.matcher(text);
        while (matcher.find()) slots.add(prefix + "_" + validateIndex(matcher.group(1)));
    }

    private static boolean hasVariables(String text) {
        return text != null && VARIABLE.matcher(text).find();
    }

    private static int validateIndex(String raw) {
        int index = Integer.parseInt(raw);
        if (index < 1 || index > 20 || !Integer.toString(index).equals(raw)) {
            throw new IllegalArgumentException("Template variable index is unsupported.");
        }
        return index;
    }
}
