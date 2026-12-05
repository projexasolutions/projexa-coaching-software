package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds only the supported, mapped text and URL-button parameter components. */
final class WhatsAppTemplatePayloadBuilder {
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{([1-9][0-9]{0,1})\\}\\}");
    private final ObjectMapper mapper;

    WhatsAppTemplatePayloadBuilder(ObjectMapper mapper) { this.mapper = mapper; }

    JsonNode build(String componentsJson, Map<String,String> requestedMapping, Map<String,String> parameters) {
        Map<String,String> mapping = requestedMapping == null ? Map.of() : requestedMapping;
        Map<String,String> values = parameters == null ? Map.of() : parameters;
        JsonNode root;
        try { root = componentsJson == null || componentsJson.isBlank() ? mapper.createArrayNode() : mapper.readTree(componentsJson); }
        catch (Exception ex) { throw new IllegalArgumentException("Template component metadata is invalid."); }
        if (!root.isArray()) throw new IllegalArgumentException("Template component metadata must be an array.");

        List<String> slots = WhatsAppTemplateComponentSlots.parse(componentsJson);
        if (!new HashSet<>(slots).equals(mapping.keySet()) || mapping.size() != slots.size()) {
            throw new IllegalArgumentException("Template slot mapping is incomplete or contains unsupported slots.");
        }
        Set<String> logicalKeys = new HashSet<>();
        for (String key : mapping.values()) {
            if (key == null || !key.matches("^[a-z][a-z0-9_]{0,63}$")) {
                throw new IllegalArgumentException("Template mapping contains an invalid logical variable.");
            }
            logicalKeys.add(key);
        }
        if (!logicalKeys.equals(values.keySet())) throw new IllegalArgumentException("Template parameters do not match the mapped logical variables.");
        for (Map.Entry<String,String> entry : values.entrySet()) {
            if (entry.getValue() == null || entry.getValue().length() > 1024) {
                throw new IllegalArgumentException("Template parameter value is invalid.");
            }
        }

        ArrayNode result = mapper.createArrayNode();
        for (JsonNode source : root) {
            String type = source.path("type").asText("").toUpperCase(Locale.ROOT);
            if ("HEADER".equals(type) || "BODY".equals(type)) {
                String text = source.path("text").asText("");
                SortedSet<Integer> indexes = variableIndexes(text);
                if (indexes.isEmpty()) continue;
                if ("HEADER".equals(type) && !source.path("format").asText("TEXT").equalsIgnoreCase("TEXT")) {
                    throw new IllegalArgumentException("Dynamic non-text headers are not supported.");
                }
                ObjectNode component = mapper.createObjectNode();
                component.put("type", type);
                ArrayNode componentParameters = mapper.createArrayNode();
                for (int index : indexes) componentParameters.add(textParameter(mapping, values, type + "_" + index));
                component.set("parameters", componentParameters);
                result.add(component);
            } else if ("BUTTONS".equals(type) && source.path("buttons").isArray()) {
                int buttonIndex = 0;
                for (JsonNode button : source.path("buttons")) {
                    String buttonType = button.path("type").asText("").toUpperCase(Locale.ROOT);
                    String buttonText = button.path("text").asText("");
                    if (hasVariables(buttonText)) throw new IllegalArgumentException("Dynamic button text is not supported.");
                    String url = button.path("url").asText("");
                    SortedSet<Integer> indexes = variableIndexes(url);
                    if (!indexes.isEmpty()) {
                        if (!"URL".equals(buttonType) || indexes.size() != 1) {
                            throw new IllegalArgumentException("Only one dynamic URL variable per URL button is supported.");
                        }
                        ObjectNode component = mapper.createObjectNode();
                        component.put("type", "button");
                        component.put("sub_type", "url");
                        component.put("index", Integer.toString(buttonIndex));
                        ArrayNode componentParameters = mapper.createArrayNode();
                        componentParameters.add(textParameter(mapping, values, "BUTTON_" + buttonIndex + "_URL_" + indexes.first()));
                        component.set("parameters", componentParameters);
                        result.add(component);
                    }
                    buttonIndex++;
                }
            } else if (hasVariables(source.path("text").asText(""))) {
                throw new IllegalArgumentException("Dynamic variables in unsupported template components are rejected.");
            }
        }
        return result;
    }

    private ObjectNode textParameter(Map<String,String> mapping, Map<String,String> values, String slot) {
        String logical = mapping.get(slot);
        String value = logical == null ? null : values.get(logical);
        if (value == null) throw new IllegalArgumentException("Mapped template parameter is missing.");
        ObjectNode parameter = mapper.createObjectNode();
        parameter.put("type", "text");
        parameter.put("text", value);
        return parameter;
    }

    private SortedSet<Integer> variableIndexes(String text) {
        SortedSet<Integer> indexes = new TreeSet<>();
        Matcher matcher = VARIABLE.matcher(text == null ? "" : text);
        while (matcher.find()) indexes.add(Integer.parseInt(matcher.group(1)));
        return indexes;
    }

    private boolean hasVariables(String text) { return VARIABLE.matcher(text == null ? "" : text).find(); }
}
