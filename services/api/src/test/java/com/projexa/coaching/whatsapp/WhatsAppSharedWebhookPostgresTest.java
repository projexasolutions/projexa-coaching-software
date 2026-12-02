package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppSharedWebhookPostgresTest {
    private static final String APP_SECRET = "01234567890123456789012345678901";
    private static final String OTHER_APP_SECRET = "abcdefabcdefabcdefabcdefabcdefab";
    private static final String SHARED_VERIFY_TOKEN = "shared-meta-verify-token-test";
    private final ObjectMapper mapper = new ObjectMapper();
    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    private record Fixture(DataSource source, JdbcTemplate db, WhatsAppSharedWebhookService shared,
                           WhatsAppWebhookService tenantWebhook) {}

    private Fixture fixture() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && url.contains("projexa_phase1")
            && (url.contains("localhost") || url.contains("127.0.0.1")),
            "Shared webhook integration tests require the dedicated projexa_phase1 PostgreSQL database.");
        String user = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        DriverManagerDataSource source = new DriverManagerDataSource(url, user, password);
        Flyway.configure().dataSource(source).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        JdbcTemplate db = new JdbcTemplate(source);
        WhatsAppConsentService consent = new WhatsAppConsentService(db, cipher);
        WhatsAppWebhookService tenantWebhook = new WhatsAppWebhookService(db, cipher, mapper, consent);
        WhatsAppSharedWebhookService shared =
            new WhatsAppSharedWebhookService(db, cipher, mapper, tenantWebhook, SHARED_VERIFY_TOKEN);
        return new Fixture(source, db, shared, tenantWebhook);
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """, UUID.class, "Shared webhook test " + suffix, "wa-shared-" + suffix,
            "wa-shared-" + suffix + "@example.test");
    }

    private void settings(JdbcTemplate db, UUID tenant, String waba, String phone, String appSecret) {
        db.update("""
            insert into tenant_whatsapp_settings(
                tenant_id,phone_number_id,business_account_id,graph_api_version,
                access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,
                enabled,connection_status)
            values(?,?,?,?,?,?,?,false,'CONNECTED')
            """, tenant, phone, waba, "v23.0",
            cipher.encrypt(tenant, "sample-access-token-not-a-real-credential"),
            cipher.encrypt(tenant, appSecret), cipher.encrypt(tenant, SHARED_VERIFY_TOKEN));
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
            values(?,?,null,?,?,'shared_webhook_test','en','{}'::jsonb,?,?,?,'SENT',?,'PAYLOAD_PATH')
            """, id, tenant, cipher.fingerprint(tenant, recipient), cipher.encrypt(tenant, recipient),
            cipher.encrypt(tenant, parameters), digest, "shared-webhook-" + UUID.randomUUID(), providerId);
        return id;
    }

    private void template(JdbcTemplate db, UUID tenant, String providerId) {
        db.update("""
            insert into whatsapp_templates(
                tenant_id,template_name,template_language,category,expected_variable_count,
                provider_status,provider_template_id)
            values(?,'shared_template','en','UTILITY',0,'PAUSED',?)
            """, tenant, providerId);
    }

    private byte[] multiWabaMessages(String waba1, String phone1, String message1,
                                     String waba2, String phone2, String message2, long timestamp) throws Exception {
        ObjectNode root = mapper.createObjectNode();
        root.put("object", "whatsapp_business_account");
        ArrayNode entries = root.putArray("entry");
        addMessageEntry(entries, waba1, phone1, message1, timestamp);
        addMessageEntry(entries, waba2, phone2, message2, timestamp + 1);
        return mapper.writeValueAsBytes(root);
    }

    private void addMessageEntry(ArrayNode entries, String waba, String phone, String messageId, long timestamp) {
        ObjectNode entry = entries.addObject();
        entry.put("id", waba);
        ArrayNode changes = entry.putArray("changes");
        ObjectNode change = changes.addObject();
        change.put("field", "messages");
        ObjectNode value = change.putObject("value");
        value.putObject("metadata").put("phone_number_id", phone);
        value.putArray("statuses").addObject()
            .put("id", messageId)
            .put("status", "delivered")
            .put("timestamp", Long.toString(timestamp))
            .put("recipient_id", "919876543210");
    }

    private byte[] templateStatus(String waba, String providerTemplateId, long timestamp) throws Exception {
        ObjectNode root = mapper.createObjectNode();
        root.put("object", "whatsapp_business_account");
        ObjectNode entry = root.putArray("entry").addObject();
        entry.put("id", waba);
        entry.put("time", Long.toString(timestamp));
        ObjectNode change = entry.putArray("changes").addObject();
        change.put("field", "message_template_status_update");
        ObjectNode value = change.putObject("value");
        value.put("message_template_id", providerTemplateId);
        value.put("message_template_name", "shared_template");
        value.put("message_template_language", "en");
        value.put("message_template_category", "UTILITY");
        value.put("event", "APPROVED");
        return mapper.writeValueAsBytes(root);
    }

    private String signature(byte[] body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }

    private WhatsAppWebhookService.ProcessingSummary process(Fixture f, byte[] body, String secret) throws Exception {
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(f.source()));
        String signed = signature(body, secret);
        return tx.execute(status -> f.shared().process(signed, body));
    }

    private void cleanup(Fixture f, UUID... tenants) {
        for (UUID tenant : tenants) {
            f.db().update("delete from whatsapp_template_webhook_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_inbound_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_webhook_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_messages where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_templates where tenant_id=?", tenant);
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

    @Test void sharedChallengeUsesTheDeploymentVerifyToken() {
        Fixture f = fixture();
        assertTrue(f.shared().verifyChallenge("subscribe", SHARED_VERIFY_TOKEN, "challenge-123"));
        assertFalse(f.shared().verifyChallenge("subscribe", "wrong-token", "challenge-123"));
        assertFalse(f.shared().verifyChallenge("unsubscribe", SHARED_VERIFY_TOKEN, "challenge-123"));
        assertFalse(f.shared().verifyChallenge("subscribe", SHARED_VERIFY_TOKEN, ""));
    }

    @Test void routesOneSignedMultiWabaCallbackToTheMatchingTenants() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        try {
            settings(f.db(), tenantA, "987654321", "123456789", APP_SECRET);
            settings(f.db(), tenantB, "987654322", "123456780", APP_SECRET);
            UUID messageA = message(f.db(), tenantA, "wamid.shared.a", "+919876543210");
            UUID messageB = message(f.db(), tenantB, "wamid.shared.b", "+919876543210");
            byte[] body = multiWabaMessages("987654321", "123456789", "wamid.shared.a",
                "987654322", "123456780", "wamid.shared.b", Instant.now().minusSeconds(5).getEpochSecond());

            var result = process(f, body, APP_SECRET);

            assertEquals(2, result.applied());
            assertEquals("DELIVERED", f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, messageA));
            assertEquals("DELIVERED", f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, messageB));
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_webhook_events where tenant_id=?", Integer.class, tenantA));
            assertEquals(1, f.db().queryForObject(
                "select count(*) from whatsapp_webhook_events where tenant_id=?", Integer.class, tenantB));
        } finally {
            cleanup(f, tenantA, tenantB);
        }
    }

    @Test void fansOutWabaTemplateStatusOnlyToTenantsUsingTheVerifiedMetaApp() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        try {
            settings(f.db(), tenantA, "987654321", "123456789", APP_SECRET);
            settings(f.db(), tenantB, "987654321", "123456780", APP_SECRET);
            template(f.db(), tenantA, "123456789012345");
            template(f.db(), tenantB, "123456789012345");
            byte[] body = templateStatus("987654321", "123456789012345",
                Instant.now().minusSeconds(2).getEpochSecond());

            var result = process(f, body, APP_SECRET);

            assertEquals(2, result.applied());
            assertEquals("APPROVED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where tenant_id=?", String.class, tenantA));
            assertEquals("APPROVED", f.db().queryForObject(
                "select provider_status from whatsapp_templates where tenant_id=?", String.class, tenantB));
        } finally {
            cleanup(f, tenantA, tenantB);
        }
    }

    @Test void rejectsMixedMetaAppSecretsBeforeWritingAnyTenantEvent() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        try {
            settings(f.db(), tenantA, "987654321", "123456789", APP_SECRET);
            settings(f.db(), tenantB, "987654322", "123456780", OTHER_APP_SECRET);
            byte[] body = multiWabaMessages("987654321", "123456789", "wamid.shared.a",
                "987654322", "123456780", "wamid.shared.b", Instant.now().minusSeconds(5).getEpochSecond());

            TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(f.source()));
            String signed = signature(body, APP_SECRET);
            ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> tx.execute(status -> f.shared().process(signed, body)));

            assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_webhook_events where tenant_id in (?,?)",
                Integer.class, tenantA, tenantB));
        } finally {
            cleanup(f, tenantA, tenantB);
        }
    }

    @Test void v59RejectsTheSamePhoneNumberBeingAssignedToTwoTenants() {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        try {
            settings(f.db(), tenantA, "987654321", "123456789", APP_SECRET);
            assertThrows(DataIntegrityViolationException.class,
                () -> settings(f.db(), tenantB, "987654321", "123456789", APP_SECRET));
        } finally {
            cleanup(f, tenantA, tenantB);
        }
    }
}
