package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class WhatsAppMessageQueueService {
    private static final String SETTINGS_SQL =
        "select enabled,connection_status from tenant_whatsapp_settings where tenant_id=?";
    private static final String INSERT_SQL = """
        insert into whatsapp_messages(tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
            template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,status)
        values(?,null,?,?,?,?,?,?,?,'PENDING_POLICY')
        on conflict (tenant_id,idempotency_key) do nothing
        """;
    private static final String LOOKUP_SQL = """
        select id,recipient_e164,recipient_hash,recipient_ciphertext,template_name,template_language,parameters_digest,status
        from whatsapp_messages where tenant_id=? and idempotency_key=?
        """;
    private static final int MAX_PARAMETERS = 20;
    private static final int MAX_PAYLOAD_BYTES = 8192;

    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final WhatsAppCredentialCipher cipher;

    public WhatsAppMessageQueueService(JdbcTemplate db, ObjectMapper mapper, WhatsAppCredentialCipher cipher) {
        this.db = db;
        this.mapper = mapper;
        this.cipher = cipher;
    }

    public record EnqueueRequest(String recipientE164, String templateName, String templateLanguage,
                                Map<String,String> parameters, String idempotencyKey) {}
    public record QueueResult(UUID messageId, String status, boolean idempotent) {}

    @Transactional
    public QueueResult enqueue(UUID tenantId, EnqueueRequest request) {
        Map<String,String> parameters = validateAndNormalize(request);
        String parameterJson = serialize(parameters);
        if (parameterJson.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("WhatsApp template parameters exceed the storage limit.");
        }
        String payloadDigest = digest(parameterJson);
        String payloadCiphertext = cipher.encrypt(tenantId, parameterJson);
        String recipientHash = cipher.fingerprint(tenantId, request.recipientE164());
        String recipientCiphertext = cipher.encrypt(tenantId, request.recipientE164());

        Map<String,Object> settings;
        try {
            settings = db.queryForMap(SETTINGS_SQL, tenantId);
        } catch (EmptyResultDataAccessException missingSettings) {
            throw new IllegalArgumentException("WhatsApp is not configured for this tenant.");
        }
        if (!Boolean.TRUE.equals(settings.get("enabled")) || !"CONNECTED".equals(settings.get("connection_status"))) {
            throw new IllegalArgumentException("WhatsApp must be enabled and connected before enqueueing.");
        }

        int inserted = db.update(INSERT_SQL, tenantId, recipientHash, recipientCiphertext, request.templateName(),
            request.templateLanguage(), payloadCiphertext, payloadDigest, request.idempotencyKey());
        Map<String,Object> existing = db.queryForMap(LOOKUP_SQL, tenantId, request.idempotencyKey());
        if (inserted == 0 && !matches(existing, request, payloadDigest, recipientHash)) {
            throw new IllegalArgumentException("The idempotency key is already used for a different message.");
        }
        Object id = existing.get("id");
        if (id == null) throw new IllegalStateException("WhatsApp queue record was not persisted.");
        return new QueueResult(id instanceof UUID uuid ? uuid : UUID.fromString(id.toString()),
            String.valueOf(existing.get("status")), inserted == 0);
    }

    private Map<String,String> validateAndNormalize(EnqueueRequest request) {
        if (request == null) throw new IllegalArgumentException("WhatsApp message request is required.");
        if (request.recipientE164() == null || !request.recipientE164().matches("^\\+[1-9][0-9]{7,14}$")) {
            throw new IllegalArgumentException("Recipient must be a valid E.164 number.");
        }
        if (request.templateName() == null || !request.templateName().matches("^[a-z0-9_]{1,128}$")) {
            throw new IllegalArgumentException("Template name is invalid.");
        }
        if (request.templateLanguage() == null || !request.templateLanguage().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")) {
            throw new IllegalArgumentException("Template language is invalid.");
        }
        if (request.idempotencyKey() == null || !request.idempotencyKey().matches("^[A-Za-z0-9._:-]{8,128}$")) {
            throw new IllegalArgumentException("Idempotency key must contain 8 to 128 safe characters.");
        }
        Map<String,String> input = request.parameters() == null ? Map.of() : request.parameters();
        if (input.size() > MAX_PARAMETERS) throw new IllegalArgumentException("Too many WhatsApp template parameters.");
        TreeMap<String,String> normalized = new TreeMap<>();
        for (Map.Entry<String,String> entry : input.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || !key.matches("^[A-Za-z0-9_]{1,64}$") || value == null || value.length() > 1024) {
                throw new IllegalArgumentException("WhatsApp template parameter is invalid.");
            }
            normalized.put(key, value);
        }
        return normalized;
    }

    private boolean matches(Map<String,Object> row, EnqueueRequest request, String payloadDigest, String recipientHash) {
        Object storedHash = row.get("recipient_hash");
        boolean recipientMatches = storedHash != null
            ? Objects.equals(String.valueOf(storedHash), recipientHash)
            : Objects.equals(String.valueOf(row.get("recipient_e164")), request.recipientE164());
        return recipientMatches
            && Objects.equals(String.valueOf(row.get("template_name")), request.templateName())
            && Objects.equals(String.valueOf(row.get("template_language")), request.templateLanguage())
            && Objects.equals(String.valueOf(row.get("parameters_digest")), payloadDigest);
    }

    private String digest(String payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("WhatsApp template parameters could not be fingerprinted.");
        }
    }

    private String serialize(Map<String,String> parameters) {
        try {
            return mapper.writeValueAsString(parameters);
        } catch (Exception ex) {
            throw new IllegalStateException("WhatsApp template parameters could not be serialized.");
        }
    }
}
