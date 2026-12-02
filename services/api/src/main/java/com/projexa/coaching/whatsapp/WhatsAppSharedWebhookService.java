package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class WhatsAppSharedWebhookService {
    private static final int MAX_BODY_BYTES = 256 * 1024;
    private static final int MAX_ENTRIES = 20;
    private static final int MAX_CHANGES_PER_ENTRY = 20;
    private static final int MAX_ITEMS_PER_CHANGE = 100;
    private static final int MAX_TOTAL_STATUSES = 500;
    private static final int MAX_TOTAL_INBOUND = 500;
    private static final int MAX_TOTAL_TEMPLATE_EVENTS = 100;

    private static final String SETTINGS_FOR_WABAS_SQL_PREFIX = """
        select s.tenant_id,s.business_account_id,s.phone_number_id,s.app_secret_ciphertext
        from tenant_whatsapp_settings s
        join tenants t on t.id=s.tenant_id and t.status='ACTIVE'
        where s.business_account_id in (
        """;
    private static final String SETTINGS_FOR_WABAS_SQL_SUFFIX = """
        )
        order by t.id
        for share of t,s
        """;

    private final JdbcTemplate db;
    private final WhatsAppCredentialCipher cipher;
    private final ObjectMapper mapper;
    private final WhatsAppWebhookService tenantWebhook;
    private final String sharedVerifyToken;

    public WhatsAppSharedWebhookService(JdbcTemplate db, WhatsAppCredentialCipher cipher,
                                        ObjectMapper mapper, WhatsAppWebhookService tenantWebhook,
                                        @Value("${app.whatsapp.shared-webhook-verify-token:}") String sharedVerifyToken) {
        this.db = db;
        this.cipher = cipher;
        this.mapper = mapper;
        this.tenantWebhook = tenantWebhook;
        this.sharedVerifyToken = sharedVerifyToken;
    }

    public boolean verifyChallenge(String mode, String verifyToken, String challenge) {
        if (!"subscribe".equals(mode) || verifyToken == null || verifyToken.isBlank()
                || verifyToken.length() > 256 || challenge == null || challenge.isBlank()
                || challenge.length() > 256 || sharedVerifyToken == null || sharedVerifyToken.isBlank()
                || sharedVerifyToken.length() > 256) {
            return false;
        }
        return constantEquals(sharedVerifyToken, verifyToken);
    }

    @Transactional
    public WhatsAppWebhookService.ProcessingSummary process(String signatureHeader, byte[] rawBody) {
        if (rawBody == null || rawBody.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook body is required.");
        }
        if (rawBody.length > MAX_BODY_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Webhook body exceeds the supported limit.");
        }

        JsonNode root;
        try {
            root = mapper.readTree(rawBody);
        } catch (Exception invalidJson) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook JSON is invalid.");
        }
        if (root == null || !"whatsapp_business_account".equals(root.path("object").asText())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported webhook object.");
        }
        JsonNode entries = root.path("entry");
        if (!entries.isArray() || entries.isEmpty() || entries.size() > MAX_ENTRIES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook entry list is invalid.");
        }

        Set<String> wabaIds = new LinkedHashSet<>();
        int totalStatuses = 0;
        int totalInbound = 0;
        int totalTemplateEvents = 0;
        for (JsonNode entry : entries) {
            String waba = entry.path("id").asText("");
            if (!waba.matches("[0-9]{5,32}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook business account identifier is invalid.");
            }
            wabaIds.add(waba);
            JsonNode changes = entry.path("changes");
            if (!changes.isArray() || changes.size() > MAX_CHANGES_PER_ENTRY) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook changes are invalid.");
            }
            for (JsonNode change : changes) {
                String field = change.path("field").asText();
                if ("message_template_status_update".equals(field)) {
                    if (++totalTemplateEvents > MAX_TOTAL_TEMPLATE_EVENTS) {
                        throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                            "Webhook contains too many template status events.");
                    }
                } else if ("messages".equals(field)) {
                    JsonNode value = change.path("value");
                    String phoneId = value.path("metadata").path("phone_number_id").asText("");
                    if (!phoneId.matches("[0-9]{5,32}")) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Webhook phone number identifier is invalid.");
                    }
                    JsonNode inbound = value.path("messages");
                    if (!inbound.isMissingNode()) {
                        if (!inbound.isArray() || inbound.size() > MAX_ITEMS_PER_CHANGE) {
                            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Webhook inbound message list is invalid.");
                        }
                        totalInbound += inbound.size();
                    }
                    JsonNode statuses = value.path("statuses");
                    if (!statuses.isMissingNode()) {
                        if (!statuses.isArray() || statuses.size() > MAX_ITEMS_PER_CHANGE) {
                            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Webhook status list is invalid.");
                        }
                        totalStatuses += statuses.size();
                    }
                    if (totalInbound > MAX_TOTAL_INBOUND || totalStatuses > MAX_TOTAL_STATUSES) {
                        throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                            "Webhook contains too many message records.");
                    }
                }
            }
        }

        String placeholders = String.join(",", java.util.Collections.nCopies(wabaIds.size(), "?"));
        String sql = SETTINGS_FOR_WABAS_SQL_PREFIX + placeholders + SETTINGS_FOR_WABAS_SQL_SUFFIX;
        List<Map<String,Object>> settings = db.queryForList(sql, wabaIds.toArray());
        if (settings.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }

        Map<String,List<Map<String,Object>>> settingsByWaba = new LinkedHashMap<>();
        Map<UUID,String> appSecretByTenant = new LinkedHashMap<>();
        Set<String> candidateSecrets = new LinkedHashSet<>();
        for (Map<String,Object> row : settings) {
            String waba = value(row, "business_account_id");
            UUID tenantId = uuid(row.get("tenant_id"));
            settingsByWaba.computeIfAbsent(waba, ignored -> new ArrayList<>()).add(row);
            try {
                String secret = cipher.decrypt(tenantId, value(row, "app_secret_ciphertext"));
                if (secret != null && !secret.isBlank()) {
                    appSecretByTenant.put(tenantId, secret);
                    candidateSecrets.add(secret);
                }
            } catch (RuntimeException unavailableCredential) {
                // A tenant with an unreadable secret is not eligible for this signed callback.
            }
        }
        for (String waba : wabaIds) {
            if (!settingsByWaba.containsKey(waba)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
            }
        }

        List<String> matchingSecrets = new ArrayList<>();
        for (String candidate : candidateSecrets) {
            if (WhatsAppWebhookSignatureVerifier.isValid(rawBody, signatureHeader, candidate)) {
                matchingSecrets.add(candidate);
            }
        }
        if (matchingSecrets.size() != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }
        String verifiedAppSecret = matchingSecrets.get(0);

        Map<String,List<Map<String,Object>>> authorizedByWaba = new LinkedHashMap<>();
        for (String waba : wabaIds) {
            List<Map<String,Object>> authorized = settingsByWaba.get(waba).stream()
                .filter(row -> {
                    String secret = appSecretByTenant.get(uuid(row.get("tenant_id")));
                    return constantEquals(verifiedAppSecret, secret);
                }).toList();
            if (authorized.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
            }
            authorizedByWaba.put(waba, authorized);
        }

        Map<UUID,Map<String,Object>> rowByTenant = new LinkedHashMap<>();
        Map<UUID,List<ObjectNode>> routedEntries = new LinkedHashMap<>();
        int unroutedIgnored = 0;
        for (JsonNode entry : entries) {
            String waba = entry.path("id").asText();
            for (JsonNode change : entry.path("changes")) {
                String field = change.path("field").asText();
                if ("message_template_status_update".equals(field)) {
                    for (Map<String,Object> row : authorizedByWaba.get(waba)) {
                        route(rowByTenant, routedEntries, row, entry, change);
                    }
                } else if ("messages".equals(field)) {
                    String phoneId = change.path("value").path("metadata").path("phone_number_id").asText();
                    List<Map<String,Object>> matches = authorizedByWaba.get(waba).stream()
                        .filter(row -> phoneId.equals(value(row, "phone_number_id"))).toList();
                    if (matches.isEmpty()) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                            "Webhook phone number does not match this tenant.");
                    }
                    if (matches.size() != 1) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Webhook phone number mapping is ambiguous.");
                    }
                    route(rowByTenant, routedEntries, matches.get(0), entry, change);
                } else {
                    unroutedIgnored++;
                }
            }
        }

        int received = 0, duplicates = 0, applied = 0, ignored = unroutedIgnored, pending = 0, inboundOptOuts = 0;
        for (Map.Entry<UUID,List<ObjectNode>> routed : routedEntries.entrySet()) {
            UUID tenantId = routed.getKey();
            ObjectNode tenantRoot = mapper.createObjectNode();
            tenantRoot.put("object", "whatsapp_business_account");
            ArrayNode tenantEntries = mapper.createArrayNode();
            routed.getValue().forEach(tenantEntries::add);
            tenantRoot.set("entry", tenantEntries);
            WhatsAppWebhookService.ProcessingSummary summary = tenantWebhook.processVerifiedTenantPayload(
                tenantId, rowByTenant.get(tenantId), tenantRoot);
            received += summary.received();
            duplicates += summary.duplicates();
            applied += summary.applied();
            ignored += summary.ignored();
            pending += summary.pending();
            inboundOptOuts += summary.inboundOptOuts();
        }
        return new WhatsAppWebhookService.ProcessingSummary(
            received, duplicates, applied, ignored, pending, inboundOptOuts);
    }

    private void route(Map<UUID,Map<String,Object>> rowByTenant,
                       Map<UUID,List<ObjectNode>> routedEntries,
                       Map<String,Object> row, JsonNode sourceEntry, JsonNode change) {
        UUID tenantId = uuid(row.get("tenant_id"));
        rowByTenant.putIfAbsent(tenantId, row);
        ObjectNode routedEntry = mapper.createObjectNode();
        routedEntry.set("id", sourceEntry.path("id").deepCopy());
        if (sourceEntry.has("time")) routedEntry.set("time", sourceEntry.path("time").deepCopy());
        ArrayNode changes = mapper.createArrayNode();
        changes.add(change.deepCopy());
        routedEntry.set("changes", changes);
        routedEntries.computeIfAbsent(tenantId, ignored -> new ArrayList<>()).add(routedEntry);
    }

    private UUID uuid(Object value) {
        if (value instanceof UUID id) return id;
        return UUID.fromString(String.valueOf(value));
    }

    private String value(Map<String,Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : value.toString();
    }

    private boolean constantEquals(String left, String right) {
        return left != null && right != null
            && MessageDigest.isEqual(left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }
}
