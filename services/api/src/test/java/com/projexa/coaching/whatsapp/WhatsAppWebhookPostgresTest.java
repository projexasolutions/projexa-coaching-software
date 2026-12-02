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
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppWebhookPostgresTest {
    private static final String APP_SECRET = "01234567890123456789012345678901";
    private static final String VERIFY_TOKEN = "verify-token-for-postgres-test";
    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    private record Fixture(DataSource source, JdbcTemplate db, WhatsAppWebhookService service) {}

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
        return new Fixture(source, db, new WhatsAppWebhookService(db, cipher, new ObjectMapper()));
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
            """, tenant, "123456789", "987654321", "v23.0",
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
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

    @Test void appliesDeliveryTransitionsAndDeduplicatesProviderRetries() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = message(f.db(), tenant, "wamid.webhook.1", "+919876543210");
            long sentAt = Instant.now().minusSeconds(30).getEpochSecond();
            assertEquals(1, process(f, tenant, payload("987654321","123456789","wamid.webhook.1","sent",sentAt,"919876543210")).applied());
            assertEquals(1, process(f, tenant, payload("987654321","123456789","wamid.webhook.1","sent",sentAt,"919876543210")).duplicates());
            assertEquals(1, process(f, tenant, payload("987654321","123456789","wamid.webhook.1","delivered",sentAt+1,"919876543210")).applied());
            assertEquals(1, process(f, tenant, payload("987654321","123456789","wamid.webhook.1","read",sentAt+2,"919876543210")).applied());
            assertEquals(1, process(f, tenant, payload("987654321","123456789","wamid.webhook.1","sent",sentAt-1,"919876543210")).ignored());
            assertEquals("READ", f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, id));
        } finally {
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

    @Test void retriesCallbackThatArrivesBeforeProviderMessageIdIsCommitted() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        byte[] body = payload("987654321","123456789","wamid.webhook.late","sent",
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
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

    @Test void rejectsInvalidSignatureAndCrossTenantWaba() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            byte[] body = payload("987654321","123456789","wamid.invalid","sent",
                Instant.now().minusSeconds(1).getEpochSecond(),"919876543210");
            TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(f.source()));
            ResponseStatusException bad = assertThrows(ResponseStatusException.class,
                () -> tx.execute(status -> f.service().process(tenant, "sha256=" + "0".repeat(64), body)));
            assertEquals(HttpStatus.UNAUTHORIZED, bad.getStatusCode());
            byte[] wrongWaba = payload("111111111","123456789","wamid.invalid","sent",
                Instant.now().minusSeconds(1).getEpochSecond(),"919876543210");
            ResponseStatusException mismatch = assertThrows(ResponseStatusException.class,
                () -> process(f, tenant, wrongWaba));
            assertEquals(HttpStatus.FORBIDDEN, mismatch.getStatusCode());
            assertEquals(0, f.db().queryForObject(
                "select count(*) from whatsapp_webhook_events where tenant_id=?", Integer.class, tenant));
        } finally {
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

    @Test void recipientMismatchIsAuditedWithoutChangingMessageStatus() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = message(f.db(), tenant, "wamid.webhook.recipient", "+919876543210");
            var result = process(f, tenant, payload("987654321","123456789","wamid.webhook.recipient",
                "delivered",Instant.now().minusSeconds(1).getEpochSecond(),"919999999999"));
            assertEquals(1, result.ignored());
            assertEquals("RECIPIENT_MISMATCH", f.db().queryForObject(
                "select processing_reason from whatsapp_webhook_events where tenant_id=?", String.class, tenant));
            assertNull(f.db().queryForObject(
                "select provider_delivery_status from whatsapp_messages where id=?", String.class, id));
        } finally {
            f.db().update("delete from tenants where id=?", tenant);
        }
    }
    @Test void failedDeliveryIsTerminalAndPhoneNumberMustMatchTenant() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant);
            UUID id = message(f.db(), tenant, "wamid.webhook.failed", "+919876543210");
            long failedAt = Instant.now().minusSeconds(10).getEpochSecond();
            var failed = process(f, tenant, payload("987654321","123456789","wamid.webhook.failed",
                "failed",failedAt,"919876543210"));
            assertEquals(1, failed.applied());

            var lateDelivered = process(f, tenant, payload("987654321","123456789","wamid.webhook.failed",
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
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

}
