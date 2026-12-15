package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppWebhookPostgresTest {
    private static final String APP_SECRET = "01234567890123456789012345678901";
    private static final String VERIFY_TOKEN = "verify-token-for-postgres-test";
    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    private record Fixture(DataSource source, JdbcTemplate db, WhatsAppWebhookService service, WhatsAppConsentService consent) {}

    private Fixture fixture() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && url.contains("projexa_phase1")
            && (url.contains("localhost") || url.contains("127.0.0.1")),
            "Webhook integration tests require the dedicated projexa_phase1 PostgreSQL database.");
        String user = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        DriverManagerDataSource source = new DriverManagerDataSource(url, user, password);
        Flyway.configure().dataSource(source).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        JdbcTemplate db = new JdbcTemplate(source);
        WhatsAppConsentService consent = new WhatsAppConsentService(db, cipher);
        return new Fixture(source, db, new WhatsAppWebhookService(db, cipher, new ObjectMapper(), consent), consent);
    }

    private String phoneNumberId(UUID tenant) {
        return "9" + String.format("%018d",
            Long.remainderUnsigned(tenant.getLeastSignificantBits(), 1_000_000_000_000_000_000L));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """, UUID.class, "Webhook test " + suffix, "wa-hook-" + suffix, "wa-hook-" + suffix + "@example.test");
    }

    private void settings(JdbcTemplate db, UUID tenant) {
        db.update("""
            insert into tenant_whatsapp_settings(
                tenant_id,phone_number_id,business_account_id,graph_api_version,
                access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,
                enabled,connection_status)
            values(?,?,?,?,?,?,?,false,'CONNECTED')
            """, tenant, phoneNumberId(tenant), "987654321", "v23.0",
            cipher.encrypt(tenant, "sample-access-token-not-a-real-credential"),
            cipher.encrypt(tenant, APP_SECRET), cipher.encrypt(tenant, VERIFY_TOKEN));
    }

    private UUID message(JdbcTemplate db, UUID tenant, String providerId, String recipient) throws Exception {
        UUID id = UUID.randomUUID();
        String parameters = "{}";
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(parameters.getBytes(StandardCharsets.UTF_8)));
        db.update("""
            insert into whatsapp_messages(
                id,tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
                template_name,template_language,parameters,parameters_ciphertext,parameters_digest,
                idempotency_key,status,provider_message_id,recipient_owner_type)
            values(?,?,null,?,?,'webhook_test','en','{}'::jsonb,?,?,?,'SENT',?,'PAYLOAD_PATH')
            """, id, tenant, cipher.fingerprint(tenant, recipient), cipher.encrypt(tenant, recipient),
            cipher.encrypt(tenant, parameters), digest, "webhook-test-" + UUID.randomUUID(), providerId);
        return id;
    }

    private byte[] payload(String waba, String phone, String messageId, String status, long timestamp, String recipient) {
        return ("""
            {"object":"whatsapp_business_account","entry":[{"id":"%s","changes":[{"field":"messages",
            "value":{"metadata":{"phone_number_id":"%s"},"statuses":[{"id":"%s","status":"%s",
            "timestamp":"%d","recipient_id":"%s"}]}}]}]}
            """).formatted(waba, phone, messageId, status, timestamp, recipient).getBytes(StandardCharsets.UTF_8);
    }

    private byte[] inboundPayload(String waba, String phone, String messageId, long timestamp,
                                  String sender, String body) {
        String json = """
            {"object":"whatsapp_business_account","entry":[{"id":"%s","changes":[{"field":"messages",
            "value":{"metadata":{"phone_number_id":"%s"},"messages":[{"from":"%s","id":"%s",
            "timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}
            """.formatted(waba, phone, sender, messageId, timestamp, body);
        return json.getBytes(StandardCharsets.UTF_8);
    }

    private String signature(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }

    private WhatsAppWebhookService.ProcessingSummary process(Fixture f, UUID tenant, byte[] body) throws Exception {
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(f.source()));
        String signed = signature(body);
        return tx.execute(status -> f.service().process(tenant, signed, body));
    }

    private void cleanup(Fixture f, UUID tenant) {
        f.db().update("delete from whatsapp_template_webhook_events where tenant_id=?", tenant);
        f.db().update("delete from whatsapp_inbound_events where tenant_id=?", tenant);
        f.db().update("delete from whatsapp_webhook_events where tenant_id=?", tenant);
        f.db().update("delete from tenants where id=?", tenant);
    }

    @Test void verifiesTenantScopedChallenge() {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            assertTrue(f.service().verifyChallenge(tenant, "subscribe", VERIFY_TOKEN, "challenge-123"));
            assertFalse(f.service().verifyChallenge(tenant, "subscribe", "wrong-token", "challenge-123"));
            assertFalse(f.service().verifyChallenge(tenant, "unsubscribe", VERIFY_TOKEN, "challenge-123"));
            assertFalse(f.service().verifyChallenge(UUID.randomUUID(), "subscribe", VERIFY_TOKEN, "challenge-123"));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void appliesDeliveryTransitionsAndDeduplicatesProviderRetries() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = message(f.db(), tenant, "wamid.webhook.1", "+919876543210");
            long sentAt = Instant.now().minusSeconds(30).getEpochSecond();
            assertEquals(1, process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.1","sent",sentAt,"919876543210")).applied());
            assertEquals(1, process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.1","sent",sentAt,"919876543210")).duplicates());
            assertEquals(1, process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.1","delivered",sentAt+1,"919876543210")).applied());
            assertEquals(1, process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.1","read",sentAt+2,"919876543210")).applied());
            assertEquals(1, process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.1","sent",sentAt-1,"919876543210")).ignored());
            assertEquals("READ", f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void retriesCallbackThatArrivesBeforeProviderMessageIdIsCommitted() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        byte[] body = payload("987654321",phoneNumberId(tenant),"wamid.webhook.late","sent",
            Instant.now().minusSeconds(10).getEpochSecond(),"919876543210");
        try {
            settings(f.db(), tenant);
            assertEquals(1, process(f, tenant, body).pending());
            assertEquals("RECEIVED", f.db().queryForObject(
                "select processing_status from whatsapp_webhook_events where tenant_id=?", String.class, tenant));
            UUID id = message(f.db(), tenant, "wamid.webhook.late", "+919876543210");
            var retry = process(f, tenant, body);
            assertEquals(1, retry.duplicates());
            assertEquals(1, retry.applied());
            assertEquals(0, retry.pending());
            assertEquals("SENT", f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void rejectsInvalidSignatureAndCrossTenantWaba() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            byte[] body = payload("987654321",phoneNumberId(tenant),"wamid.invalid","sent",
                Instant.now().minusSeconds(1).getEpochSecond(),"919876543210");
            TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(f.source()));
            ResponseStatusException bad = assertThrows(ResponseStatusException.class,
                () -> tx.execute(status -> f.service().process(tenant, "sha256=" + "0".repeat(64), body)));
            assertEquals(HttpStatus.UNAUTHORIZED, bad.getStatusCode());
            byte[] wrongWaba = payload("111111111",phoneNumberId(tenant),"wamid.invalid","sent",
                Instant.now().minusSeconds(1).getEpochSecond(),"919876543210");
            ResponseStatusException mismatch = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, wrongWaba));
            assertEquals(HttpStatus.FORBIDDEN, mismatch.getStatusCode());
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_webhook_events where tenant_id=?", Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void recipientMismatchIsAuditedWithoutChangingMessageStatus() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = message(f.db(), tenant, "wamid.webhook.recipient", "+919876543210");
            var result = process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.recipient",
                "delivered",Instant.now().minusSeconds(1).getEpochSecond(),"919999999999"));
            assertEquals(1, result.ignored());
            assertEquals("RECIPIENT_MISMATCH", f.db().queryForObject(
                "select processing_reason from whatsapp_webhook_events where tenant_id=?", String.class, tenant));
            assertNull(f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }
    @Test void failedDeliveryIsTerminalAndPhoneNumberMustMatchTenant() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = message(f.db(), tenant, "wamid.webhook.failed", "+919876543210");
            long failedAt = Instant.now().minusSeconds(10).getEpochSecond();
            var failed = process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.failed",
                "failed",failedAt,"919876543210"));
            assertEquals(1, failed.applied());

            var lateDelivered = process(f, tenant, payload("987654321",phoneNumberId(tenant),"wamid.webhook.failed",
                "delivered",failedAt+1,"919876543210"));
            assertEquals(1, lateDelivered.ignored());
            assertEquals("FAILED", f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, id));

            byte[] wrongPhone = payload("987654321","111111111","wamid.webhook.other",
                "sent",failedAt+2,"919876543210");
            ResponseStatusException mismatch = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, wrongPhone));
            assertEquals(HttpStatus.FORBIDDEN, mismatch.getStatusCode());
            assertEquals(2, f.db().queryForObject(
                "select count(*) from whatsapp_webhook_events where tenant_id=?", Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void inboundStopRevokesConsentAndDuplicateDeliveryIsIdempotent() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        String recipient = "+919876543210";
        byte[] body = inboundPayload("987654321",phoneNumberId(tenant),"wamid.inbound.stop",
            Instant.now().minusSeconds(2).getEpochSecond(),"919876543210","  stop  ");
        try {
            settings(f.db(), tenant);
            f.consent().optIn(tenant, recipient, "WEB_FORM", "form-1234");
            var first = process(f, tenant, body);
            assertEquals(1, first.inboundOptOuts());
            assertEquals("REVOKED", f.consent().status(tenant, recipient).get("status"));
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_consent_events where tenant_id=? and event_type='OPT_OUT' and source='INBOUND_KEYWORD'",
                Integer.class, tenant));
            assertEquals("STOP", f.db().queryForObject(
                "select opt_out_keyword from whatsapp_inbound_events where tenant_id=?", String.class, tenant));
            assertEquals(cipher.fingerprint(tenant, recipient), f.db().queryForObject(
                "select sender_hash from whatsapp_inbound_events where tenant_id=?", String.class, tenant));

            var duplicate = process(f, tenant, body);
            assertEquals(1, duplicate.duplicates());
            assertEquals(0, duplicate.inboundOptOuts());
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_consent_events where tenant_id=? and event_type='OPT_OUT'",
                Integer.class, tenant));
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_inbound_events where tenant_id=?", Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void unsubscribeFromUnknownSenderCreatesRevocationWithoutStoringMessageBody() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        String recipient = "+919111122222";
        byte[] body = inboundPayload("987654321",phoneNumberId(tenant),"wamid.inbound.unsubscribe",
            Instant.now().minusSeconds(1).getEpochSecond(),"919111122222","UNSUBSCRIBE");
        try {
            settings(f.db(), tenant);
            var result = process(f, tenant, body);
            assertEquals(1, result.inboundOptOuts());
            assertEquals("REVOKED", f.consent().status(tenant, recipient).get("status"));
            assertFalse(f.db().queryForObject("""
                select exists(select 1 from information_schema.columns
                where table_schema='public' and table_name='whatsapp_inbound_events'
                and column_name in ('message_body','raw_payload','sender_e164'))
                """, Boolean.class));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void ordinaryInboundTextIsAcknowledgedWithoutCreatingConsentOrMessageRecords() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        byte[] body = inboundPayload("987654321",phoneNumberId(tenant),"wamid.inbound.hello",
            Instant.now().minusSeconds(1).getEpochSecond(),"919876543210","Hello Projexa");
        try {
            settings(f.db(), tenant);
            var result = process(f, tenant, body);
            assertEquals(1, result.ignored());
            assertEquals(0, result.inboundOptOuts());
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_inbound_events where tenant_id=?", Integer.class, tenant));
            assertEquals("NOT_RECORDED", f.consent().status(tenant, "+919876543210").get("status"));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void inboundOptOutRequiresTheConfiguredTenantPhoneNumber() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        byte[] body = inboundPayload("987654321","111111111","wamid.inbound.wrong-phone",
            Instant.now().minusSeconds(1).getEpochSecond(),"919876543210","STOP");
        try {
            settings(f.db(), tenant);
            ResponseStatusException mismatch = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, body));
            assertEquals(HttpStatus.FORBIDDEN, mismatch.getStatusCode());
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_inbound_events where tenant_id=?", Integer.class, tenant));
            assertEquals("NOT_RECORDED", f.consent().status(tenant, "+919876543210").get("status"));
        } finally {
            cleanup(f, tenant);
        }
    }


    @Test void conflictingInboundProviderMessageIdIsRejectedInsteadOfCountedAsDuplicate() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        String providerMessageId = "wamid.inbound.conflict";
        byte[] first = inboundPayload("987654321", phoneNumberId(tenant), providerMessageId,
            Instant.now().minusSeconds(2).getEpochSecond(), "919876543210", "STOP");
        byte[] conflict = inboundPayload("987654321", phoneNumberId(tenant), providerMessageId,
            Instant.now().minusSeconds(1).getEpochSecond(), "919111122222", "UNSUBSCRIBE");
        try {
            settings(f.db(), tenant);
            assertEquals(1, process(f, tenant, first).inboundOptOuts());

            ResponseStatusException rejected = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, conflict));
            assertEquals(HttpStatus.CONFLICT, rejected.getStatusCode());
            assertEquals("REVOKED", f.consent().status(tenant, "+919876543210").get("status"));
            assertEquals("NOT_RECORDED", f.consent().status(tenant, "+919111122222").get("status"));
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_inbound_events where tenant_id=?", Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void rejectsMoreThanFiveHundredInboundMessagesAcrossWebhookChangesBeforeCommit() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(1).getEpochSecond();
        ObjectMapper mapper = new ObjectMapper();
        var root = mapper.createObjectNode();
        root.put("object", "whatsapp_business_account");
        var entries = root.putArray("entry");
        var entry = entries.addObject();
        entry.put("id", "987654321");
        var changes = entry.putArray("changes");
        for (int change = 0; change < 6; change++) {
            var changeNode = changes.addObject();
            changeNode.put("field", "messages");
            var value = changeNode.putObject("value");
            value.putObject("metadata").put("phone_number_id", phoneNumberId(tenant));
            var messages = value.putArray("messages");
            for (int message = 0; message < 100; message++) {
                var inbound = messages.addObject();
                inbound.put("from", "919876543210");
                inbound.put("id", "wamid.batch." + change + "." + message);
                inbound.put("timestamp", Long.toString(timestamp));
                inbound.put("type", "text");
                inbound.putObject("text").put("body", "STOP");
            }
        }
        byte[] body = mapper.writeValueAsBytes(root);
        assertTrue(body.length < 256 * 1024, "The test payload must remain within the request-body limit.");

        try {
            settings(f.db(), tenant);
            ResponseStatusException rejected = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, body));
            assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, rejected.getStatusCode());
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_inbound_events where tenant_id=?", Integer.class, tenant));
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_consent_events where tenant_id=? and event_type='OPT_OUT'",
                Integer.class, tenant));
            assertEquals("NOT_RECORDED", f.consent().status(tenant, "+919876543210").get("status"));
        } finally {
            cleanup(f, tenant);
        }
    }

    private UUID template(JdbcTemplate db, UUID tenant, String name, String providerId, String status,
                          Instant checkedAt, Instant eventAt) {
        UUID id = UUID.randomUUID();
        db.update("""
            insert into whatsapp_templates(
                id,tenant_id,template_name,template_language,category,expected_variable_count,
                provider_status,provider_template_id,provider_status_checked_at,provider_status_event_at,components_json)
            values(?,?,?,'en','UTILITY',0,?,?,?,?,?::jsonb)
            """, id, tenant, name, status, providerId,
            checkedAt == null ? null : Timestamp.from(checkedAt),
            eventAt == null ? null : Timestamp.from(eventAt),
            "[{\"type\":\"BODY\",\"text\":\"Fee reminder\"}]");
        return id;
    }

    private byte[] templateStatusPayload(String waba, long timestamp, String providerId,
                                         String name, String language, String event, String reason) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var root = mapper.createObjectNode();
        root.put("object", "whatsapp_business_account");
        var entries = root.putArray("entry");
        var entry = entries.addObject();
        entry.put("id", waba);
        entry.put("time", timestamp);
        var changes = entry.putArray("changes");
        var change = changes.addObject();
        change.put("field", "message_template_status_update");
        var value = change.putObject("value");
        value.put("event", event);
        value.put("message_template_id", providerId);
        value.put("message_template_name", name);
        value.put("message_template_language", language);
        if (reason == null) value.putNull("reason"); else value.put("reason", reason);
        value.put("message_template_category", "UTILITY");
        return mapper.writeValueAsBytes(root);
    }

    @Test void templateStatusWebhookAppliesAndDeduplicatesProviderApproval() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(20).getEpochSecond();
        try {
            settings(f.db(), tenant);
            UUID id = template(f.db(), tenant, "fee_reminder", "123456789012345", "PENDING_SYNC", null, null);
            byte[] body = templateStatusPayload("987654321", timestamp, "123456789012345",
                "fee_reminder", "en", "APPROVED", "NONE");
            var applied = process(f, tenant, body);
            assertEquals(1, applied.applied());
            assertEquals("APPROVED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where id=?", String.class, id));
            assertEquals(Instant.ofEpochSecond(timestamp), f.db().queryForObject(
                "select provider_status_event_at from whatsapp_templates where id=?", Timestamp.class, id).toInstant());
            assertEquals("PROCESSED", f.db().queryForObject(
                "select processing_status from whatsapp_template_webhook_events where tenant_id=?",
                String.class, tenant));
            var duplicate = process(f, tenant, body);
            assertEquals(1, duplicate.duplicates());
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_template_webhook_events where tenant_id=?", Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void staleApprovalCannotReactivateTemplateAfterNewerRejection() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long rejectedAt = Instant.now().minusSeconds(10).getEpochSecond();
        try {
            settings(f.db(), tenant);
            UUID id = template(f.db(), tenant, "fee_reminder", "123456789012345", "PENDING_SYNC", null, null);
            assertEquals(1, process(f, tenant, templateStatusPayload("987654321", rejectedAt + 1,
                "123456789012345", "fee_reminder", "en", "REJECTED", "INVALID_FORMAT")).applied());
            var stale = process(f, tenant, templateStatusPayload("987654321", rejectedAt,
                "123456789012345", "fee_reminder", "en", "APPROVED", "NONE"));
            assertEquals(1, stale.ignored());
            assertEquals("REJECTED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where id=?", String.class, id));
            assertEquals("STALE_PROVIDER_TIMESTAMP", f.db().queryForObject("""
                select processing_reason from whatsapp_template_webhook_events
                where tenant_id=? and provider_event='APPROVED'
                """, String.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void newerReinstatementCanReactivateARejectedTemplate() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long rejectedAt = Instant.now().minusSeconds(10).getEpochSecond();
        try {
            settings(f.db(), tenant);
            UUID id = template(f.db(), tenant, "fee_reminder", "123456789012345", "PENDING_SYNC", null, null);
            process(f, tenant, templateStatusPayload("987654321", rejectedAt,
                "123456789012345", "fee_reminder", "en", "REJECTED", "INVALID_FORMAT"));
            var reinstated = process(f, tenant, templateStatusPayload("987654321", rejectedAt + 1,
                "123456789012345", "fee_reminder", "en", "REINSTATED", "NONE"));
            assertEquals(1, reinstated.applied());
            assertEquals("APPROVED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void unknownTemplateStatusFailsClosedAsPaused() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = template(f.db(), tenant, "fee_reminder", "123456789012345", "APPROVED", null, null);
            var result = process(f, tenant, templateStatusPayload("987654321",
                Instant.now().minusSeconds(2).getEpochSecond(), "123456789012345",
                "fee_reminder", "en", "FUTURE_PROVIDER_EVENT", null));
            assertEquals(1, result.applied());
            assertEquals("PAUSED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where id=?", String.class, id));
            assertEquals("UNRECOGNIZED_PROVIDER_EVENT", f.db().queryForObject(
                "select provider_status_reason from whatsapp_templates where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void conflictingTemplateEventsForSameProviderTimestampReturnConflict() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(5).getEpochSecond();
        try {
            settings(f.db(), tenant);
            UUID id = template(f.db(), tenant, "fee_reminder", "123456789012345", "PENDING_SYNC", null, null);
            process(f, tenant, templateStatusPayload("987654321", timestamp, "123456789012345",
                "fee_reminder", "en", "REJECTED", "INVALID_FORMAT"));
            ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, templateStatusPayload("987654321", timestamp, "123456789012345",
                    "fee_reminder", "en", "APPROVED", "NONE")));
            assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
            assertEquals("REJECTED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where id=?", String.class, id));
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_template_webhook_events where tenant_id=?", Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void templateStatusForAnotherTenantsTemplateCannotCrossTenantBoundary() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        try {
            settings(f.db(), tenantA);
            settings(f.db(), tenantB);
            UUID idB = template(f.db(), tenantB, "fee_reminder", "123456789012345", "APPROVED", null, null);
            var result = process(f, tenantA, templateStatusPayload("987654321",
                Instant.now().minusSeconds(2).getEpochSecond(), "123456789012345",
                "fee_reminder", "en", "REJECTED", "INVALID_FORMAT"));
            assertEquals(1, result.ignored());
            assertEquals("APPROVED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where id=?", String.class, idB));
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_template_webhook_events where tenant_id=?", Integer.class, tenantB));
        } finally {
            cleanup(f, tenantA);
            cleanup(f, tenantB);
        }
    }

    @Test void templateStatusUpdateWaitsForFinalSendTemplateReadLock() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(2).getEpochSecond();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> holder = null;
        Future<WhatsAppWebhookService.ProcessingSummary> update = null;
        try {
            settings(f.db(), tenant);
            template(f.db(), tenant, "fee_reminder", "123456789012345", "APPROVED", null, null);
            holder = executor.submit(() -> new TransactionTemplate(
                new DataSourceTransactionManager(f.source())).execute(status -> {
                    f.db().queryForObject("""
                        select id from whatsapp_templates where tenant_id=? and provider_template_id=? for share
                        """, UUID.class, tenant, "123456789012345");
                    locked.countDown();
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Lock release timed out.");
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(ex);
                    }
                    return null;
                }));
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            update = executor.submit(() -> process(f, tenant, templateStatusPayload("987654321", timestamp,
                "123456789012345", "fee_reminder", "en", "PAUSED", "NONE")));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            boolean blocked = false;
            while (System.nanoTime() < deadline) {
                blocked = Boolean.TRUE.equals(f.db().queryForObject("""
                    select exists(
                        select 1 from pg_stat_activity
                        where datname=current_database() and wait_event_type='Lock'
                          and query like '%whatsapp_templates%'
                          and cardinality(pg_blocking_pids(pid))>0
                    )
                    """, Boolean.class));
                if (blocked) break;
                Thread.sleep(25);
            }
            if (update.isDone()) {
                try { update.get(); } catch (Exception failure) {
                    throw new AssertionError("Template status processing failed before acquiring the template row lock.", failure);
                }
            }
            assertTrue(blocked, "Template status update must wait behind the final-send template lock.");
            assertFalse(update.isDone());
            release.countDown();
            holder.get(5, TimeUnit.SECONDS);
            assertEquals(1, update.get(5, TimeUnit.SECONDS).applied());
            assertEquals("PAUSED", f.db().queryForObject("""
                select provider_status from whatsapp_templates where tenant_id=? and template_name='fee_reminder'
                """, String.class, tenant));
        } finally {
            release.countDown();
            if (update != null) try { update.get(5, TimeUnit.SECONDS); } catch (Exception ignored) {}
            if (holder != null) try { holder.get(5, TimeUnit.SECONDS); } catch (Exception ignored) {}
            executor.shutdownNow();
            cleanup(f, tenant);
        }
    }

}
