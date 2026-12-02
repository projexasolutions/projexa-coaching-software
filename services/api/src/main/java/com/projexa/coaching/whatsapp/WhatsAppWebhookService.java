package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WhatsAppWebhookService {
    private static final int MAX_BODY_BYTES = 256 * 1024;
    private static final int MAX_ENTRIES = 20;
    private static final int MAX_CHANGES_PER_ENTRY = 20;
    private static final int MAX_STATUSES_PER_CHANGE = 100;
    private static final int MAX_TOTAL_STATUSES = 500;
    private static final int MAX_TOTAL_INBOUND_MESSAGES = 500;
    private static final int MAX_TOTAL_TEMPLATE_STATUS_EVENTS = 100;
    private static final int MAX_TOTAL_TEMPLATE_SIGNAL_EVENTS = 100;
    private static final int MAX_TOTAL_PHONE_SIGNAL_EVENTS = 100;
    private static final int MAX_PENDING_ATTEMPTS = 10;

    private static final String VERIFY_SQL = """
        select s.webhook_verify_token_ciphertext
        from tenant_whatsapp_settings s
        join tenants t on t.id=s.tenant_id and t.status='ACTIVE'
        where s.tenant_id=?
        """;
    private static final String SETTINGS_SQL = """
        select s.business_account_id,s.phone_number_id,s.verified_phone_number,s.app_secret_ciphertext
        from tenant_whatsapp_settings s
        join tenants t on t.id=s.tenant_id
        where s.tenant_id=? and t.status='ACTIVE'
        for share of t,s
        """;
    private static final String SETTINGS_LOOKUP_SQL = """
        select s.business_account_id,s.phone_number_id,s.verified_phone_number,s.app_secret_ciphertext
        from tenant_whatsapp_settings s
        join tenants t on t.id=s.tenant_id
        where s.tenant_id=? and t.status='ACTIVE'
        """;
    private static final String INSERT_EVENT_SQL = """
        insert into whatsapp_webhook_events(
            id,tenant_id,event_key,event_type,provider_message_id,provider_status,
            provider_timestamp,recipient_hash,provider_error_code,payload_digest,processing_status)
        values(?,?,?,'MESSAGE_STATUS',?,?,?,?,?,?,'RECEIVED')
        on conflict (tenant_id,event_key) do nothing
        """;
    private static final String INSERT_INBOUND_SQL = """
        insert into whatsapp_inbound_events(
            id,tenant_id,provider_message_id,event_key,sender_hash,opt_out_keyword,
            provider_timestamp,payload_digest,consent_source_reference)
        values(?,?,?,?,?,?,?,?,?)
        on conflict (tenant_id,provider_message_id) do nothing
        """;

    private static final String INSERT_TEMPLATE_STATUS_EVENT_SQL = """
        insert into whatsapp_template_webhook_events(
            id,tenant_id,event_key,provider_template_id,template_name,template_language,
            provider_event,mapped_status,provider_timestamp,reason_code,payload_digest,processing_status)
        values(?,?,?,?,?,?,?,?,?,?,?,'RECEIVED')
        on conflict do nothing
        """;
    private static final String LOCK_TEMPLATE_STATUS_EVENT_SQL = """
        select event_key,provider_template_id,template_name,template_language,provider_event,
            mapped_status,provider_timestamp,reason_code,payload_digest
        from whatsapp_template_webhook_events
        where tenant_id=? and (event_key=? or (provider_template_id=? and provider_timestamp=?))
        for update
        """;
    private static final String LOCK_TEMPLATE_SQL = """
        select id,provider_status,provider_status_checked_at,provider_status_event_at,category,
            provider_quality_event_at,provider_category_event_at,provider_category_sync_at
        from whatsapp_templates
        where tenant_id=? and provider_template_id=? and template_name=? and template_language=?
        for update
        """;
    private static final String UPDATE_TEMPLATE_STATUS_SQL = """
        update whatsapp_templates
        set provider_status=?,provider_status_event_at=?,provider_status_event_key=?,
            provider_status_checked_at=?,provider_status_reason=?,updated_at=now()
        where tenant_id=? and id=?
        """;
    private static final String COMPLETE_TEMPLATE_STATUS_EVENT_SQL = """
        update whatsapp_template_webhook_events
        set processing_status=?,processing_reason=?,processed_at=now()
        where tenant_id=? and event_key=? and processing_status='RECEIVED'
        """;
    private static final String INSERT_TEMPLATE_SIGNAL_EVENT_SQL = """
        insert into whatsapp_template_signal_webhook_events(
            id,tenant_id,event_key,provider_template_id,template_name,template_language,
            event_type,previous_value,new_value,provider_timestamp,scheduled_at,payload_digest,processing_status)
        values(?,?,?,?,?,?,?,?,?,?,?,?, 'RECEIVED')
        on conflict do nothing
        """;
    private static final String LOCK_TEMPLATE_SIGNAL_EVENT_SQL = """
        select event_key,provider_template_id,template_name,template_language,event_type,
            previous_value,new_value,provider_timestamp,scheduled_at,payload_digest
        from whatsapp_template_signal_webhook_events
        where tenant_id=? and (event_key=? or
            (provider_template_id=? and provider_timestamp=? and event_type=?))
        for update
        """;
    private static final String COMPLETE_TEMPLATE_SIGNAL_EVENT_SQL = """
        update whatsapp_template_signal_webhook_events
        set processing_status=?,processing_reason=?,processed_at=now()
        where tenant_id=? and event_key=? and processing_status='RECEIVED'
        """;
    private static final String UPDATE_TEMPLATE_QUALITY_SQL = """
        update whatsapp_templates
        set provider_quality_score=?,provider_quality_event_at=?,provider_quality_event_key=?,updated_at=now()
        where tenant_id=? and id=?
        """;
    private static final String UPDATE_TEMPLATE_CATEGORY_PENDING_SQL = """
        update whatsapp_templates
        set pending_category=?,pending_category_at=?,provider_category_event_at=?,
            provider_category_event_key=?,updated_at=now()
        where tenant_id=? and id=?
        """;
    private static final String UPDATE_TEMPLATE_CATEGORY_APPLIED_SQL = """
        update whatsapp_templates
        set category=?,pending_category=null,pending_category_at=null,
            provider_category_event_at=?,provider_category_event_key=?,updated_at=now()
        where tenant_id=? and id=?
        """;

    private static final String INSERT_PHONE_SIGNAL_EVENT_SQL = """
        insert into whatsapp_phone_signal_webhook_events(
            id,tenant_id,event_key,phone_fingerprint,event_type,limit_tier,provider_timestamp,payload_digest,processing_status)
        values(?,?,?,?,?,?,?,?, 'RECEIVED')
        on conflict do nothing
        """;
    private static final String LOCK_PHONE_SIGNAL_EVENT_SQL = """
        select event_key,phone_fingerprint,event_type,limit_tier,provider_timestamp,payload_digest
        from whatsapp_phone_signal_webhook_events
        where tenant_id=? and (event_key=? or (phone_fingerprint=? and provider_timestamp=?))
        for update
        """;
    private static final String LATEST_PHONE_SIGNAL_EVENT_SQL = """
        select provider_timestamp
        from whatsapp_phone_signal_webhook_events
        where tenant_id=? and phone_fingerprint=? and processing_status='PROCESSED'
        order by provider_timestamp desc
        limit 1
        """;
    private static final String COMPLETE_PHONE_SIGNAL_EVENT_SQL = """
        update whatsapp_phone_signal_webhook_events
        set processing_status=?,processing_reason=?,processed_at=now()
        where tenant_id=? and event_key=? and processing_status='RECEIVED'
        """;
    private static final String LOCK_EVENT_SQL = """
        select processing_status from whatsapp_webhook_events
        where tenant_id=? and event_key=? for update
        """;
    private static final String LOCK_INBOUND_SQL = """
        select event_key,sender_hash,opt_out_keyword,payload_digest
        from whatsapp_inbound_events
        where tenant_id=? and provider_message_id=? for update
        """;
    private static final String ATTEMPT_EVENT_SQL = """
        update whatsapp_webhook_events
        set attempt_count=attempt_count+1,last_attempt_at=now()
        where tenant_id=? and event_key=? and processing_status='RECEIVED'
        returning attempt_count
        """;
    private static final String LOCK_MESSAGE_SQL = """
        select id,status,recipient_hash,provider_delivery_status,provider_delivery_status_at
        from whatsapp_messages
        where tenant_id=? and provider_message_id=?
        for update
        """;
    private static final String UPDATE_MESSAGE_SQL = """
        update whatsapp_messages
        set provider_delivery_status=?,provider_delivery_status_at=?,updated_at=now()
        where tenant_id=? and id=?
        """;
    private static final String COMPLETE_EVENT_SQL = """
        update whatsapp_webhook_events
        set processing_status=?,processing_reason=?,processed_at=now()
        where tenant_id=? and event_key=? and processing_status='RECEIVED'
        """;

    private final JdbcTemplate db;
    private final WhatsAppCredentialCipher cipher;
    private final ObjectMapper mapper;
    private final WhatsAppConsentService consent;

    public WhatsAppWebhookService(JdbcTemplate db, WhatsAppCredentialCipher cipher, ObjectMapper mapper,
                                  WhatsAppConsentService consent) {
        this.db = db;
        this.cipher = cipher;
        this.mapper = mapper;
        this.consent = consent;
    }

    public record ProcessingSummary(int received, int duplicates, int applied, int ignored, int pending, int inboundOptOuts) {}
    private record StatusEvent(String messageId, String status, Instant timestamp,
                               String recipientHash, String errorCode, String eventKey, String payloadDigest) {}
    private record InboundOptOutEvent(String messageId, String recipientE164, String keyword, Instant timestamp,
                                      String senderHash, String eventKey, String payloadDigest, String sourceReference) {}
    private record TemplateStatusEvent(String providerTemplateId, String templateName, String language,
                                       String providerEvent, String mappedStatus, Instant timestamp,
                                       String reasonCode, String eventKey, String payloadDigest) {}
    private record TemplateSignalEvent(String providerTemplateId, String templateName, String language,
                                       String eventType, String previousValue, String newValue,
                                       Instant timestamp, Instant scheduledAt, String eventKey, String payloadDigest) {}
    private record PhoneSignalEvent(String phoneFingerprint, String eventType, String limitTier,
                                    Instant timestamp, String eventKey, String payloadDigest) {}

    public boolean verifyChallenge(UUID tenantId, String mode, String verifyToken, String challenge) {
        if (tenantId == null || !"subscribe".equals(mode)
                || verifyToken == null || verifyToken.isBlank() || verifyToken.length() > 256
                || challenge == null || challenge.isBlank() || challenge.length() > 256) return false;
        List<Map<String,Object>> rows = db.queryForList(VERIFY_SQL, tenantId);
        if (rows.size() != 1) return false;
        try {
            String expected = cipher.decrypt(tenantId, value(rows.get(0), "webhook_verify_token_ciphertext"));
            return constantEquals(expected, verifyToken);
        } catch (RuntimeException unavailableCredential) {
            return false;
        }
    }

    @Transactional
    public ProcessingSummary process(UUID tenantId, String signatureHeader, byte[] rawBody) {
        if (tenantId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tenant path is required.");
        if (rawBody == null || rawBody.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook body is required.");
        }
        if (rawBody.length > MAX_BODY_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Webhook body exceeds the supported limit.");
        }
        List<Map<String,Object>> settings = db.queryForList(SETTINGS_LOOKUP_SQL, tenantId);
        if (settings.size() != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Webhook tenant configuration was not found.");
        }
        Map<String,Object> setting = settings.get(0);
        String appSecret;
        try {
            appSecret = cipher.decrypt(tenantId, value(setting, "app_secret_ciphertext"));
        } catch (RuntimeException invalidCredential) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }
        if (!WhatsAppWebhookSignatureVerifier.isValid(rawBody, signatureHeader, appSecret)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }

        // Acquire lifecycle locks only after the original callback signature is valid.
        List<Map<String,Object>> lockedSettings = db.queryForList(SETTINGS_SQL, tenantId);
        if (lockedSettings.size() != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }
        Map<String,Object> lockedSetting = lockedSettings.get(0);
        String lockedSecret;
        try {
            lockedSecret = cipher.decrypt(tenantId, value(lockedSetting, "app_secret_ciphertext"));
        } catch (RuntimeException changedCredential) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }
        if (!constantEquals(appSecret, lockedSecret)
                || !java.util.Objects.equals(value(setting, "business_account_id"), value(lockedSetting, "business_account_id"))
                || !java.util.Objects.equals(value(setting, "phone_number_id"), value(lockedSetting, "phone_number_id"))
                || !java.util.Objects.equals(value(setting, "verified_phone_number"), value(lockedSetting, "verified_phone_number"))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook signature could not be verified.");
        }
        setting = lockedSetting;

        JsonNode root;
        try {
            root = mapper.readTree(rawBody);
        } catch (Exception invalidJson) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook JSON is invalid.");
        }
        return processParsed(tenantId, setting, root);
    }

    ProcessingSummary processVerifiedTenantPayload(UUID tenantId, Map<String,Object> setting, JsonNode root) {
        if (tenantId == null || setting == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Verified webhook tenant context is required.");
        }
        return processParsed(tenantId, setting, root);
    }

    private ProcessingSummary processParsed(UUID tenantId, Map<String,Object> setting, JsonNode root) {
        if (root == null || !"whatsapp_business_account".equals(root.path("object").asText())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported webhook object.");
        }
        JsonNode entries = root.path("entry");
        if (!entries.isArray() || entries.size() > MAX_ENTRIES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook entry list is invalid.");
        }

        String expectedWaba = value(setting, "business_account_id");
        String expectedPhone = value(setting, "phone_number_id");
        int received = 0, duplicates = 0, applied = 0, ignored = 0, pending = 0;
        int inboundOptOuts = 0, totalStatuses = 0, totalInboundMessages = 0, totalTemplateStatusEvents = 0;
        int totalTemplateSignalEvents = 0;
        int totalPhoneSignalEvents = 0;

        for (JsonNode entry : entries) {
            if (!expectedWaba.equals(entry.path("id").asText())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Webhook business account does not match this tenant.");
            }
            JsonNode changes = entry.path("changes");
            if (!changes.isArray() || changes.size() > MAX_CHANGES_PER_ENTRY) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook changes are invalid.");
            }
            for (JsonNode change : changes) {
                String field = change.path("field").asText();
                if ("message_template_status_update".equals(field)) {
                    if (++totalTemplateStatusEvents > MAX_TOTAL_TEMPLATE_STATUS_EVENTS) {
                        throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                            "Webhook contains too many template status events.");
                    }
                    TemplateStatusEvent event = parseTemplateStatus(tenantId, entry.path("time"), change.path("value"));
                    received++;
                    Timestamp providerTimestamp = Timestamp.from(event.timestamp());
                    int inserted = db.update(INSERT_TEMPLATE_STATUS_EVENT_SQL, UUID.randomUUID(), tenantId,
                        event.eventKey(), event.providerTemplateId(), event.templateName(), event.language(),
                        event.providerEvent(), event.mappedStatus(), providerTimestamp, event.reasonCode(), event.payloadDigest());
                    if (inserted == 0) {
                        List<Map<String,Object>> existing = db.queryForList(LOCK_TEMPLATE_STATUS_EVENT_SQL,
                            tenantId, event.eventKey(), event.providerTemplateId(), providerTimestamp);
                        if (existing.size() != 1 || !matchesTemplateStatusEvent(existing.get(0), event)) {
                            throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Template status event conflicts with an existing provider event.");
                        }
                        duplicates++;
                        continue;
                    }
                    List<Map<String,Object>> templates = db.queryForList(LOCK_TEMPLATE_SQL, tenantId,
                        event.providerTemplateId(), event.templateName(), event.language());
                    if (templates.size() != 1) {
                        completeTemplateStatusEvent(tenantId, event.eventKey(), "IGNORED",
                            templates.isEmpty() ? "TEMPLATE_NOT_FOUND" : "TEMPLATE_ID_AMBIGUOUS");
                        ignored++;
                        continue;
                    }
                    Map<String,Object> template = templates.get(0);
                    Instant currentEventAt = instant(template.get("provider_status_event_at"));
                    Instant lastSyncAt = instant(template.get("provider_status_checked_at"));
                    String currentStatus = value(template, "provider_status");
                    if (currentEventAt != null && !event.timestamp().isAfter(currentEventAt)) {
                        completeTemplateStatusEvent(tenantId, event.eventKey(), "IGNORED", "STALE_PROVIDER_TIMESTAMP");
                        ignored++;
                        continue;
                    }
                    if (currentEventAt == null && lastSyncAt != null
                            && "APPROVED".equals(event.mappedStatus()) && !"APPROVED".equals(currentStatus)) {
                        completeTemplateStatusEvent(tenantId, event.eventKey(), "IGNORED",
                            "APPROVAL_REQUIRES_PROVIDER_SYNC");
                        ignored++;
                        continue;
                    }
                    db.update(UPDATE_TEMPLATE_STATUS_SQL, event.mappedStatus(), providerTimestamp,
                        event.eventKey(), providerTimestamp, event.reasonCode(), tenantId, template.get("id"));
                    completeTemplateStatusEvent(tenantId, event.eventKey(), "PROCESSED", "APPLIED");
                    applied++;
                    continue;
                }
                if ("message_template_quality_update".equals(field) || "template_category_update".equals(field)) {
                    if (++totalTemplateSignalEvents > MAX_TOTAL_TEMPLATE_SIGNAL_EVENTS) {
                        throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                            "Webhook contains too many template quality/category events.");
                    }
                    TemplateSignalEvent event = parseTemplateSignal(tenantId, entry.path("time"), field, change.path("value"));
                    received++;
                    Timestamp providerTimestamp = Timestamp.from(event.timestamp());
                    Timestamp scheduledAt = event.scheduledAt() == null ? null : Timestamp.from(event.scheduledAt());
                    int inserted = db.update(INSERT_TEMPLATE_SIGNAL_EVENT_SQL, UUID.randomUUID(), tenantId,
                        event.eventKey(), event.providerTemplateId(), event.templateName(), event.language(),
                        event.eventType(), event.previousValue(), event.newValue(), providerTimestamp,
                        scheduledAt, event.payloadDigest());
                    if (inserted == 0) {
                        List<Map<String,Object>> existing = db.queryForList(LOCK_TEMPLATE_SIGNAL_EVENT_SQL,
                            tenantId, event.eventKey(), event.providerTemplateId(), providerTimestamp, event.eventType());
                        if (existing.size() != 1 || !matchesTemplateSignalEvent(existing.get(0), event)) {
                            throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Template quality/category event conflicts with an existing provider event.");
                        }
                        duplicates++;
                        continue;
                    }
                    List<Map<String,Object>> templates = db.queryForList(LOCK_TEMPLATE_SQL, tenantId,
                        event.providerTemplateId(), event.templateName(), event.language());
                    if (templates.size() != 1) {
                        completeTemplateSignalEvent(tenantId, event.eventKey(), "IGNORED",
                            templates.isEmpty() ? "TEMPLATE_NOT_FOUND" : "TEMPLATE_ID_AMBIGUOUS");
                        ignored++;
                        continue;
                    }
                    Map<String,Object> template = templates.get(0);
                    if ("TEMPLATE_QUALITY".equals(event.eventType())) {
                        Instant currentAt = instant(template.get("provider_quality_event_at"));
                        if (currentAt != null && !event.timestamp().isAfter(currentAt)) {
                            completeTemplateSignalEvent(tenantId, event.eventKey(), "IGNORED", "STALE_PROVIDER_TIMESTAMP");
                            ignored++;
                            continue;
                        }
                        db.update(UPDATE_TEMPLATE_QUALITY_SQL, event.newValue(), providerTimestamp,
                            event.eventKey(), tenantId, template.get("id"));
                    } else {
                        Instant currentAt = later(instant(template.get("provider_category_event_at")),
                            instant(template.get("provider_category_sync_at")));
                        if (currentAt != null && !event.timestamp().isAfter(currentAt)) {
                            completeTemplateSignalEvent(tenantId, event.eventKey(), "IGNORED", "STALE_PROVIDER_TIMESTAMP");
                            ignored++;
                            continue;
                        }
                        String currentCategory = value(template, "category");
                        if ("TEMPLATE_CATEGORY_PENDING".equals(event.eventType())) {
                            if (!event.previousValue().equals(currentCategory)) {
                                completeTemplateSignalEvent(tenantId, event.eventKey(), "IGNORED",
                                    "CURRENT_CATEGORY_MISMATCH");
                                ignored++;
                                continue;
                            }
                            if (event.scheduledAt() == null || !event.scheduledAt().isAfter(Instant.now())) {
                                completeTemplateSignalEvent(tenantId, event.eventKey(), "IGNORED",
                                    "SCHEDULED_CATEGORY_TIME_ELAPSED");
                                ignored++;
                                continue;
                            }
                            db.update(UPDATE_TEMPLATE_CATEGORY_PENDING_SQL, event.newValue(), scheduledAt,
                                providerTimestamp, event.eventKey(), tenantId, template.get("id"));
                        } else {
                            if (!event.previousValue().equals(currentCategory)
                                    && !event.newValue().equals(currentCategory)) {
                                completeTemplateSignalEvent(tenantId, event.eventKey(), "IGNORED",
                                    "PREVIOUS_CATEGORY_MISMATCH");
                                ignored++;
                                continue;
                            }
                            db.update(UPDATE_TEMPLATE_CATEGORY_APPLIED_SQL, event.newValue(), providerTimestamp,
                                event.eventKey(), tenantId, template.get("id"));
                        }
                    }
                    completeTemplateSignalEvent(tenantId, event.eventKey(), "PROCESSED", "APPLIED");
                    applied++;
                    continue;
                }
                if ("phone_number_quality_update".equals(field)) {
                    if (++totalPhoneSignalEvents > MAX_TOTAL_PHONE_SIGNAL_EVENTS) {
                        throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                            "Webhook contains too many phone-number quality events.");
                    }
                    PhoneSignalEvent event = parsePhoneSignal(tenantId, expectedWaba, entry.path("time"), change.path("value"),
                        value(setting, "verified_phone_number"));
                    received++;
                    // Serialize only this tenant/phone watermark; unrelated message/template callbacks remain concurrent.
                    db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))",
                        tenantId + ":" + event.phoneFingerprint());
                    Timestamp providerTimestamp = Timestamp.from(event.timestamp());
                    int inserted = db.update(INSERT_PHONE_SIGNAL_EVENT_SQL, UUID.randomUUID(), tenantId,
                        event.eventKey(), event.phoneFingerprint(), event.eventType(), event.limitTier(),
                        providerTimestamp, event.payloadDigest());
                    if (inserted == 0) {
                        List<Map<String,Object>> existing = db.queryForList(LOCK_PHONE_SIGNAL_EVENT_SQL,
                            tenantId, event.eventKey(), event.phoneFingerprint(), providerTimestamp);
                        if (existing.size() != 1 || !matchesPhoneSignalEvent(existing.get(0), event)) {
                            throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Phone-number quality event conflicts with an existing provider event.");
                        }
                        duplicates++;
                        continue;
                    }
                    List<Map<String,Object>> latest = db.queryForList(LATEST_PHONE_SIGNAL_EVENT_SQL,
                        tenantId, event.phoneFingerprint());
                    if (!latest.isEmpty() && !event.timestamp().isAfter(instant(latest.get(0).get("provider_timestamp")))) {
                        completePhoneSignalEvent(tenantId, event.eventKey(), "IGNORED", "STALE_PROVIDER_TIMESTAMP");
                        ignored++;
                        continue;
                    }
                    completePhoneSignalEvent(tenantId, event.eventKey(), "PROCESSED", "APPLIED");
                    applied++;
                    continue;
                }
                if (!"messages".equals(field)) {
                    ignored++;
                    continue;
                }
                JsonNode value = change.path("value");
                if (!expectedPhone.equals(value.path("metadata").path("phone_number_id").asText())) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Webhook phone number does not match this tenant.");
                }
                JsonNode inboundMessages = value.path("messages");
                if (!inboundMessages.isMissingNode()) {
                    if (!inboundMessages.isArray() || inboundMessages.size() > MAX_STATUSES_PER_CHANGE) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook inbound message list is invalid.");
                    }
                    totalInboundMessages += inboundMessages.size();
                    if (totalInboundMessages > MAX_TOTAL_INBOUND_MESSAGES) {
                        throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Webhook contains too many inbound messages.");
                    }
                    for (JsonNode inboundNode : inboundMessages) {
                        InboundOptOutEvent inbound = parseInboundOptOut(tenantId, inboundNode);
                        if (inbound == null) {
                            ignored++;
                            continue;
                        }
                        received++;
                        int insertedInbound = db.update(INSERT_INBOUND_SQL, UUID.randomUUID(), tenantId,
                            inbound.messageId(), inbound.eventKey(), inbound.senderHash(), inbound.keyword(),
                            Timestamp.from(inbound.timestamp()), inbound.payloadDigest(), inbound.sourceReference());
                        if (insertedInbound == 0) {
                            List<Map<String,Object>> existing = db.queryForList(
                                LOCK_INBOUND_SQL, tenantId, inbound.messageId());
                            if (existing.size() != 1
                                    || !constantEquals(inbound.eventKey(), value(existing.get(0), "event_key"))
                                    || !constantEquals(inbound.senderHash(), value(existing.get(0), "sender_hash"))
                                    || !constantEquals(inbound.keyword(), value(existing.get(0), "opt_out_keyword"))
                                    || !constantEquals(inbound.payloadDigest(), value(existing.get(0), "payload_digest"))) {
                                throw new ResponseStatusException(HttpStatus.CONFLICT,
                                    "Inbound provider message identifier conflicts with an existing event.");
                            }
                            duplicates++;
                            continue;
                        }
                        // Uses the same tenant+recipient advisory lock as final dispatch.
                        // The inbound event and consent revocation commit or roll back together.
                        consent.optOut(tenantId, inbound.recipientE164(), "INBOUND_KEYWORD", inbound.sourceReference());
                        inboundOptOuts++;
                    }
                }

                JsonNode statuses = value.path("statuses");
                if (statuses.isMissingNode()) continue; // Inbound messages are a later milestone.
                if (!statuses.isArray() || statuses.size() > MAX_STATUSES_PER_CHANGE) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook status list is invalid.");
                }
                totalStatuses += statuses.size();
                if (totalStatuses > MAX_TOTAL_STATUSES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Webhook contains too many status records.");
                }
                for (JsonNode statusNode : statuses) {
                    StatusEvent event = parseStatus(tenantId, statusNode);
                    if (event == null) {
                        ignored++;
                        continue;
                    }
                    received++;
                    int inserted = db.update(INSERT_EVENT_SQL, UUID.randomUUID(), tenantId, event.eventKey(),
                        event.messageId(), event.status(), Timestamp.from(event.timestamp()), event.recipientHash(),
                        event.errorCode(), event.payloadDigest());
                    if (inserted == 0) {
                        List<Map<String,Object>> existing = db.queryForList(LOCK_EVENT_SQL, tenantId, event.eventKey());
                        if (existing.isEmpty() || !"RECEIVED".equals(value(existing.get(0), "processing_status"))) {
                            duplicates++;
                            continue;
                        }
                        duplicates++;
                    }

                    Integer attempts = db.queryForObject(ATTEMPT_EVENT_SQL, Integer.class, tenantId, event.eventKey());
                    if (attempts == null) {
                        duplicates++;
                        continue;
                    }
                    List<Map<String,Object>> messages = db.queryForList(LOCK_MESSAGE_SQL, tenantId, event.messageId());
                    if (messages.isEmpty()) {
                        if (attempts >= MAX_PENDING_ATTEMPTS) {
                            completeEvent(tenantId, event.eventKey(), "IGNORED", "MESSAGE_NOT_FOUND_AFTER_RETRIES");
                            ignored++;
                        } else {
                            pending++;
                        }
                        continue;
                    }
                    if (messages.size() != 1) {
                        completeEvent(tenantId, event.eventKey(), "IGNORED", "MESSAGE_ID_AMBIGUOUS");
                        ignored++;
                        continue;
                    }

                    Map<String,Object> message = messages.get(0);
                    if (!"SENT".equals(value(message, "status"))) {
                        completeEvent(tenantId, event.eventKey(), "IGNORED", "MESSAGE_NOT_SENT");
                        ignored++;
                        continue;
                    }
                    if (!constantEquals(event.recipientHash(), value(message, "recipient_hash"))) {
                        completeEvent(tenantId, event.eventKey(), "IGNORED", "RECIPIENT_MISMATCH");
                        ignored++;
                        continue;
                    }
                    String currentStatus = value(message, "provider_delivery_status");
                    Instant currentAt = instant(message.get("provider_delivery_status_at"));
                    if (!canAdvance(currentStatus, currentAt, event.status(), event.timestamp())) {
                        completeEvent(tenantId, event.eventKey(), "IGNORED", "STALE_STATUS");
                        ignored++;
                        continue;
                    }
                    db.update(UPDATE_MESSAGE_SQL, event.status(), Timestamp.from(event.timestamp()),
                        tenantId, message.get("id"));
                    completeEvent(tenantId, event.eventKey(), "PROCESSED", "APPLIED");
                    applied++;
                }
            }
        }
        return new ProcessingSummary(received, duplicates, applied, ignored, pending, inboundOptOuts);
    }

    private PhoneSignalEvent parsePhoneSignal(UUID tenantId, String expectedWaba, JsonNode entryTime, JsonNode value, String verifiedPhone) {
        if (value == null || !value.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality payload is invalid.");
        }
        String timestampText = entryTime == null ? "" : entryTime.asText("");
        if (!timestampText.matches("[0-9]{1,12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality timestamp is invalid.");
        }
        Instant timestamp;
        try {
            timestamp = Instant.ofEpochSecond(Long.parseLong(timestampText));
        } catch (Exception invalidTimestamp) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality timestamp is invalid.");
        }
        if (timestamp.isAfter(Instant.now().plusSeconds(300))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality timestamp is in the future.");
        }

        String normalizedPhone = WhatsAppPhoneNumberIdentity.normalizeDisplayPhone(
            value.path("display_phone_number").asText(""));
        if (normalizedPhone == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality display number is invalid.");
        }
        String normalizedVerifiedPhone = WhatsAppPhoneNumberIdentity.normalizeDisplayPhone(verifiedPhone);
        if (normalizedVerifiedPhone == null || !normalizedPhone.equals(normalizedVerifiedPhone)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Phone-number quality event does not match this tenant's verified display number.");
        }

        String eventType = value.path("event").asText("").trim().toUpperCase(java.util.Locale.ROOT);
        String limitTier = value.path("max_daily_conversations_per_business").asText("")
            .trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("ONBOARDING", "THROUGHPUT_UPGRADE").contains(eventType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality event type is invalid.");
        }
        if (!List.of("TIER_50", "TIER_250", "TIER_2K", "TIER_10K", "TIER_100K",
                "TIER_NOT_SET", "TIER_UNLIMITED").contains(limitTier)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number throughput tier is invalid.");
        }

        String fingerprint = cipher.fingerprint(tenantId, expectedWaba + "\n+" + normalizedPhone);
        String canonical = tenantId + "\n" + fingerprint + "\n" + eventType + "\n" + timestamp.getEpochSecond();
        try {
            return new PhoneSignalEvent(fingerprint, eventType, limitTier, timestamp,
                sha256(canonical.getBytes(StandardCharsets.UTF_8)),
                sha256((canonical + "\n" + limitTier).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception serializationFailure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone-number quality event could not be normalized.");
        }
    }

    private boolean matchesPhoneSignalEvent(Map<String,Object> row, PhoneSignalEvent event) {
        return constantEquals(event.eventKey(), value(row, "event_key"))
            && constantEquals(event.phoneFingerprint(), value(row, "phone_fingerprint"))
            && constantEquals(event.eventType(), value(row, "event_type"))
            && constantEquals(event.limitTier(), value(row, "limit_tier"))
            && java.util.Objects.equals(event.timestamp(), instant(row.get("provider_timestamp")))
            && constantEquals(event.payloadDigest(), value(row, "payload_digest"));
    }

    private void completePhoneSignalEvent(UUID tenantId, String eventKey, String status, String reason) {
        db.update(COMPLETE_PHONE_SIGNAL_EVENT_SQL, status, reason, tenantId, eventKey);
    }

    private TemplateSignalEvent parseTemplateSignal(UUID tenantId, JsonNode entryTime, String field, JsonNode value) {
        if (value == null || !value.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template signal payload is invalid.");
        }
        String timestampText = entryTime == null ? "" : entryTime.asText("");
        String providerTemplateId = value.path("message_template_id").asText("");
        String templateName = value.path("message_template_name").asText("");
        String language = value.path("message_template_language").asText("");
        if (!timestampText.matches("[0-9]{1,12}") || !providerTemplateId.matches("[0-9]{1,32}")
                || !templateName.matches("[a-z0-9_]{1,128}")
                || !language.matches("[a-z]{2,3}([_-][A-Za-z]{2,8})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template signal identity or timestamp is invalid.");
        }
        Instant timestamp;
        try {
            timestamp = Instant.ofEpochSecond(Long.parseLong(timestampText));
        } catch (Exception invalidTimestamp) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template signal timestamp is invalid.");
        }
        if (timestamp.isAfter(Instant.now().plusSeconds(300))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template signal timestamp is in the future.");
        }

        String eventType;
        String previousValue;
        String newValue;
        Instant scheduledAt = null;
        if ("message_template_quality_update".equals(field)) {
            eventType = "TEMPLATE_QUALITY";
            previousValue = value.path("previous_quality_score").asText("").trim().toUpperCase(java.util.Locale.ROOT);
            newValue = value.path("new_quality_score").asText("").trim().toUpperCase(java.util.Locale.ROOT);
            if (!List.of("GREEN", "YELLOW", "RED", "UNKNOWN").contains(previousValue)
                    || !List.of("GREEN", "YELLOW", "RED", "UNKNOWN").contains(newValue)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template quality score is invalid.");
            }
        } else if ("template_category_update".equals(field)) {
            String correctCategory = value.path("correct_category").asText("").trim().toUpperCase(java.util.Locale.ROOT);
            String currentOrPrevious = value.path("new_category").asText("").trim().toUpperCase(java.util.Locale.ROOT);
            String previousCategory = value.path("previous_category").asText("").trim().toUpperCase(java.util.Locale.ROOT);
            if (!List.of("UTILITY", "MARKETING", "AUTHENTICATION").contains(currentOrPrevious)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template category is invalid.");
            }
            if (!correctCategory.isBlank() || value.has("category_update_timestamp")) {
                if (!List.of("UTILITY", "MARKETING", "AUTHENTICATION").contains(correctCategory)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pending template category is invalid.");
                }
                String scheduledText = value.path("category_update_timestamp").asText("");
                if (!scheduledText.matches("[0-9]{1,12}")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scheduled template category timestamp is invalid.");
                }
                try {
                    scheduledAt = Instant.ofEpochSecond(Long.parseLong(scheduledText));
                } catch (Exception invalidTimestamp) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scheduled template category timestamp is invalid.");
                }
                if (!scheduledAt.isAfter(timestamp) || scheduledAt.isAfter(Instant.now().plusSeconds(90L * 24 * 60 * 60))) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scheduled template category timestamp is outside the supported range.");
                }
                eventType = "TEMPLATE_CATEGORY_PENDING";
                previousValue = currentOrPrevious;
                newValue = correctCategory;
            } else {
                if (!List.of("UTILITY", "MARKETING", "AUTHENTICATION").contains(previousCategory)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Previous template category is invalid.");
                }
                eventType = "TEMPLATE_CATEGORY_APPLIED";
                previousValue = previousCategory;
                newValue = currentOrPrevious;
            }
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported template signal field.");
        }

        String canonical = tenantId + "\n" + providerTemplateId + "\n" + templateName + "\n"
            + language + "\n" + eventType + "\n" + previousValue + "\n" + newValue + "\n"
            + timestamp.getEpochSecond() + "\n" + (scheduledAt == null ? "" : scheduledAt.getEpochSecond());
        try {
            return new TemplateSignalEvent(providerTemplateId, templateName, language, eventType,
                previousValue, newValue, timestamp, scheduledAt,
                sha256(canonical.getBytes(StandardCharsets.UTF_8)),
                sha256((canonical + "\n" + field).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception serializationFailure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template signal could not be normalized.");
        }
    }

    private boolean matchesTemplateSignalEvent(Map<String,Object> row, TemplateSignalEvent event) {
        return constantEquals(event.eventKey(), value(row, "event_key"))
            && constantEquals(event.providerTemplateId(), value(row, "provider_template_id"))
            && constantEquals(event.templateName(), value(row, "template_name"))
            && constantEquals(event.language(), value(row, "template_language"))
            && constantEquals(event.eventType(), value(row, "event_type"))
            && constantEquals(event.previousValue(), value(row, "previous_value"))
            && constantEquals(event.newValue(), value(row, "new_value"))
            && java.util.Objects.equals(event.timestamp(), instant(row.get("provider_timestamp")))
            && java.util.Objects.equals(event.scheduledAt(), instant(row.get("scheduled_at")))
            && constantEquals(event.payloadDigest(), value(row, "payload_digest"));
    }

    private void completeTemplateSignalEvent(UUID tenantId, String eventKey, String status, String reason) {
        db.update(COMPLETE_TEMPLATE_SIGNAL_EVENT_SQL, status, reason, tenantId, eventKey);
    }

    private Instant later(Instant left, Instant right) {
        if (left == null) return right;
        if (right == null) return left;
        return left.isAfter(right) ? left : right;
    }

    private TemplateStatusEvent parseTemplateStatus(UUID tenantId, JsonNode entryTime, JsonNode value) {
        if (value == null || !value.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template status payload is invalid.");
        }
        String timestampText = entryTime == null ? "" : entryTime.asText("");
        String providerTemplateId = value.path("message_template_id").asText("");
        String templateName = value.path("message_template_name").asText("");
        String language = value.path("message_template_language").asText("");
        String providerEvent = value.path("event").asText("").trim().toUpperCase(java.util.Locale.ROOT);
        if (!timestampText.matches("[0-9]{1,12}")
                || !providerTemplateId.matches("[0-9]{1,32}")
                || !templateName.matches("[a-z0-9_]{1,128}")
                || !language.matches("[a-z]{2,3}([_-][A-Za-z]{2,8})?")
                || !providerEvent.matches("[A-Z][A-Z0-9_]{0,31}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template status fields are invalid.");
        }
        Instant timestamp;
        try {
            timestamp = Instant.ofEpochSecond(Long.parseLong(timestampText));
        } catch (Exception invalidTimestamp) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template status timestamp is invalid.");
        }
        if (timestamp.isAfter(Instant.now().plusSeconds(300))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template status timestamp is in the future.");
        }
        String reasonCode = null;
        JsonNode reason = value.path("reason");
        if (reason.isTextual()) {
            String candidate = reason.asText().trim().toUpperCase(java.util.Locale.ROOT);
            if (candidate.matches("[A-Z0-9_]{1,64}")) reasonCode = candidate;
        }
        String category = value.path("message_template_category").asText("").trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("UTILITY", "MARKETING", "AUTHENTICATION").contains(category)) category = "";
        String mappedStatus = mapTemplateProviderEvent(providerEvent);
        String storedReason = reasonCode;
        if (storedReason == null && "PAUSED".equals(mappedStatus)) {
            storedReason = isKnownTemplateProviderEvent(providerEvent)
                ? "PROVIDER_EVENT_" + providerEvent : "UNRECOGNIZED_PROVIDER_EVENT";
        } else if (storedReason == null && "REJECTED".equals(mappedStatus)) {
            storedReason = "PROVIDER_EVENT_REJECTED";
        }
        String canonical = tenantId + "\n" + providerTemplateId + "\n" + templateName + "\n"
            + language + "\n" + providerEvent + "\n" + timestamp.getEpochSecond() + "\n"
            + (reasonCode == null ? "" : reasonCode);
        try {
            String eventKey = sha256(canonical.getBytes(StandardCharsets.UTF_8));
            String payloadDigest = sha256((canonical + "\n" + category).getBytes(StandardCharsets.UTF_8));
            return new TemplateStatusEvent(providerTemplateId, templateName, language, providerEvent,
                mappedStatus, timestamp, storedReason, eventKey, payloadDigest);
        } catch (Exception serializationFailure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template status event could not be normalized.");
        }
    }

    private String mapTemplateProviderEvent(String event) {
        return switch (event) {
            case "APPROVED", "REINSTATED" -> "APPROVED";
            case "REJECTED" -> "REJECTED";
            default -> "PAUSED";
        };
    }

    private boolean isKnownTemplateProviderEvent(String event) {
        return List.of("APPROVED", "REJECTED", "PAUSED", "DISABLED", "PENDING_DELETION",
            "DELETED", "ARCHIVED", "UNARCHIVED", "FLAGGED", "LOCKED", "IN_APPEAL",
            "PENDING", "LIMIT_EXCEEDED", "REINSTATED").contains(event);
    }

    private boolean matchesTemplateStatusEvent(Map<String,Object> row, TemplateStatusEvent event) {
        return constantEquals(event.eventKey(), value(row, "event_key"))
            && constantEquals(event.providerTemplateId(), value(row, "provider_template_id"))
            && constantEquals(event.templateName(), value(row, "template_name"))
            && constantEquals(event.language(), value(row, "template_language"))
            && constantEquals(event.providerEvent(), value(row, "provider_event"))
            && constantEquals(event.mappedStatus(), value(row, "mapped_status"))
            && java.util.Objects.equals(event.reasonCode(), value(row, "reason_code"))
            && constantEquals(event.payloadDigest(), value(row, "payload_digest"))
            && event.timestamp().equals(instant(row.get("provider_timestamp")));
    }

    private void completeTemplateStatusEvent(UUID tenantId, String eventKey, String status, String reason) {
        db.update(COMPLETE_TEMPLATE_STATUS_EVENT_SQL, status, reason, tenantId, eventKey);
    }

    private InboundOptOutEvent parseInboundOptOut(UUID tenantId, JsonNode node) {
        if (!"text".equals(node.path("type").asText())) return null;
        String body = node.path("text").path("body").asText("");
        String normalized = body.strip().toUpperCase(java.util.Locale.ROOT);
        String keyword = switch (normalized) {
            case "STOP" -> "STOP";
            case "STOP ALL" -> "STOP_ALL";
            case "UNSUBSCRIBE" -> "UNSUBSCRIBE";
            case "CANCEL" -> "CANCEL";
            case "END" -> "END";
            case "QUIT" -> "QUIT";
            default -> null;
        };
        if (keyword == null) return null;

        String messageId = node.path("id").asText("");
        String sender = node.path("from").asText("");
        String digits = sender.startsWith("+") ? sender.substring(1) : sender;
        String timestampText = node.path("timestamp").asText("");
        if (messageId.isBlank() || messageId.length() > 128
                || messageId.chars().anyMatch(Character::isISOControl)
                || !digits.matches("[1-9][0-9]{7,14}")
                || !timestampText.matches("[0-9]{1,12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inbound opt-out fields are invalid.");
        }
        Instant timestamp;
        try {
            timestamp = Instant.ofEpochSecond(Long.parseLong(timestampText));
        } catch (Exception invalidTimestamp) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inbound opt-out timestamp is invalid.");
        }
        if (timestamp.isAfter(Instant.now().plusSeconds(300))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inbound opt-out timestamp is in the future.");
        }
        String recipientE164 = "+" + digits;
        String senderHash = cipher.fingerprint(tenantId, recipientE164);
        String canonical = tenantId + "\n" + messageId + "\n" + senderHash + "\n" + keyword;
        try {
            String payloadCanonical = canonical + "\n" + timestamp.getEpochSecond();
            return new InboundOptOutEvent(messageId, recipientE164, keyword, timestamp, senderHash,
                sha256(canonical.getBytes(StandardCharsets.UTF_8)),
                sha256(payloadCanonical.getBytes(StandardCharsets.UTF_8)),
                sha256(messageId.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception serializationFailure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inbound opt-out could not be normalized.");
        }
    }

    private StatusEvent parseStatus(UUID tenantId, JsonNode node) {
        String rawStatus = node.path("status").asText("").toLowerCase(java.util.Locale.ROOT);
        String status = switch (rawStatus) {
            case "sent" -> "SENT";
            case "delivered" -> "DELIVERED";
            case "read" -> "READ";
            case "failed" -> "FAILED";
            default -> null;
        };
        if (status == null) return null;
        String messageId = node.path("id").asText("");
        String timestampText = node.path("timestamp").asText("");
        String recipient = node.path("recipient_id").asText("");
        if (messageId.isBlank() || messageId.length() > 128
                || messageId.chars().anyMatch(Character::isISOControl)
                || !timestampText.matches("[0-9]{1,12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook status fields are invalid.");
        }
        String digits = recipient.startsWith("+") ? recipient.substring(1) : recipient;
        if (!digits.matches("[1-9][0-9]{7,14}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook recipient identifier is invalid.");
        }
        Instant timestamp;
        try {
            timestamp = Instant.ofEpochSecond(Long.parseLong(timestampText));
        } catch (Exception invalidTimestamp) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook timestamp is invalid.");
        }
        if (timestamp.isAfter(Instant.now().plusSeconds(300))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook timestamp is in the future.");
        }
        String errorCode = "";
        JsonNode errors = node.path("errors");
        if (errors.isArray() && errors.size() > 0) {
            JsonNode code = errors.get(0).path("code");
            if (code.isNumber() || code.isTextual()) errorCode = code.asText();
            if (errorCode.length() > 64) errorCode = errorCode.substring(0, 64);
        }
        String recipientHash = cipher.fingerprint(tenantId, "+" + digits);
        String canonical = tenantId + "\n" + messageId + "\n" + status + "\n"
            + timestamp.getEpochSecond() + "\n" + recipientHash + "\n" + errorCode;
        try {
            return new StatusEvent(messageId, status, timestamp, recipientHash, errorCode,
                sha256(canonical.getBytes(StandardCharsets.UTF_8)), sha256(mapper.writeValueAsBytes(node)));
        } catch (Exception serializationFailure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook status could not be normalized.");
        }
    }

    private void completeEvent(UUID tenantId, String eventKey, String status, String reason) {
        db.update(COMPLETE_EVENT_SQL, status, reason, tenantId, eventKey);
    }

    private boolean canAdvance(String current, Instant currentAt, String incoming, Instant incomingAt) {
        if (current == null) return true;
        if (currentAt != null && incomingAt.isBefore(currentAt)) return false;
        if (current.equals(incoming)) return true;
        return switch (current) {
            case "SENT" -> List.of("DELIVERED", "READ", "FAILED").contains(incoming);
            case "DELIVERED" -> "READ".equals(incoming);
            case "READ", "FAILED" -> false;
            default -> false;
        };
    }

    private Instant instant(Object value) {
        if (value == null) return null;
        if (value instanceof Instant instant) return instant;
        if (value instanceof OffsetDateTime offset) return offset.toInstant();
        if (value instanceof Timestamp timestamp) return timestamp.toInstant();
        return null;
    }

    private String sha256(byte[] value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
    }

    private boolean constantEquals(String left, String right) {
        return left != null && right != null
            && MessageDigest.isEqual(left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }

    private String value(Map<String,Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : value.toString();
    }
}
