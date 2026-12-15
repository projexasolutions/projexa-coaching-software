package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppTemplateSignalWebhookPostgresTest {
    private static final String APP_SECRET = "01234567890123456789012345678901";
    private static final String OTHER_APP_SECRET = "abcdefabcdefabcdefabcdefabcdefab";
    private static final String WABA = "987654321";
    private static final String SHARED_VERIFY_TOKEN = "template-signal-shared-verify";
    private static final String COMPONENTS = "[{\"type\":\"BODY\",\"text\":\"Hello\"}]";
    private final ObjectMapper mapper = new ObjectMapper();
    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    private record Fixture(DataSource source, JdbcTemplate db, WhatsAppWebhookService tenantWebhook,
                           WhatsAppSharedWebhookService sharedWebhook) {}

    private Fixture fixture() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && url.contains("projexa_phase1")
            && (url.contains("localhost") || url.contains("127.0.0.1")),
            "Template signal integration tests require the dedicated projexa_phase1 PostgreSQL database.");
        String user = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        DriverManagerDataSource source = new DriverManagerDataSource(url, user, password);
        Flyway.configure().dataSource(source).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        JdbcTemplate db = new JdbcTemplate(source);
        WhatsAppConsentService consent = new WhatsAppConsentService(db, cipher);
        WhatsAppWebhookService tenantWebhook = new WhatsAppWebhookService(db, cipher, mapper, consent);
        WhatsAppSharedWebhookService shared = new WhatsAppSharedWebhookService(
            db, cipher, mapper, tenantWebhook, SHARED_VERIFY_TOKEN);
        return new Fixture(source, db, tenantWebhook, shared);
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """, UUID.class, "Template signal " + suffix, "wa-signal-" + suffix,
            "wa-signal-" + suffix + "@example.test");
    }

    private String phoneId(UUID tenant) {
        return "9" + String.format("%018d",
            Long.remainderUnsigned(tenant.getLeastSignificantBits(), 1_000_000_000_000_000_000L));
    }

    private String encryptedToken(UUID tenant) {
        return cipher.encrypt(tenant, "sample-token-not-a-real-credential");
    }

    private void settings(JdbcTemplate db, UUID tenant, String appSecret) {
        db.update("""
            insert into tenant_whatsapp_settings(
                tenant_id,phone_number_id,business_account_id,graph_api_version,
                access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,
                enabled,connection_status)
            values(?,?,?,?,?,?,?,false,'CONNECTED')
            """, tenant, phoneId(tenant), WABA, "v27.0", encryptedToken(tenant),
            cipher.encrypt(tenant, appSecret), cipher.encrypt(tenant, SHARED_VERIFY_TOKEN));
    }

    private void settingsWithVerifiedPhone(JdbcTemplate db, UUID tenant, String appSecret, String displayPhone) {
        settings(db, tenant, appSecret);
        db.update("update tenant_whatsapp_settings set verified_phone_number=? where tenant_id=?",
            displayPhone, tenant);
    }

    private UUID template(JdbcTemplate db, UUID tenant, String category) {
        return db.queryForObject("""
            insert into whatsapp_templates(
                tenant_id,template_name,template_language,category,expected_variable_count,
                provider_status,provider_template_id,components_json)
            values(?,'fee_reminder','en',?,0,'APPROVED','123456789012345',?::jsonb)
            returning id
            """, UUID.class, tenant, category, COMPONENTS);
    }

    private ObjectNode identityValue(String id, String name, String language) {
        ObjectNode value = mapper.createObjectNode();
        value.put("message_template_id", id);
        value.put("message_template_name", name);
        value.put("message_template_language", language);
        return value;
    }

    private byte[] payload(String field, ObjectNode value, long timestamp) throws Exception {
        ObjectNode root = mapper.createObjectNode();
        root.put("object", "whatsapp_business_account");
        ObjectNode entry = root.putArray("entry").addObject();
        entry.put("id", WABA);
        entry.put("time", timestamp);
        ObjectNode change = entry.putArray("changes").addObject();
        change.put("field", field);
        change.set("value", value);
        return mapper.writeValueAsBytes(root);
    }

    private byte[] qualityPayload(String previous, String next, long timestamp) throws Exception {
        ObjectNode value = identityValue("123456789012345", "fee_reminder", "en");
        value.put("previous_quality_score", previous);
        value.put("new_quality_score", next);
        return payload("message_template_quality_update", value, timestamp);
    }

    private byte[] pendingCategoryPayload(String current, String next, long timestamp, long scheduledAt) throws Exception {
        ObjectNode value = identityValue("123456789012345", "fee_reminder", "en");
        value.put("new_category", current);
        value.put("correct_category", next);
        value.put("category_update_timestamp", scheduledAt);
        return payload("template_category_update", value, timestamp);
    }

    private byte[] completedCategoryPayload(String previous, String next, long timestamp) throws Exception {
        ObjectNode value = identityValue("123456789012345", "fee_reminder", "en");
        value.put("previous_category", previous);
        value.put("new_category", next);
        return payload("template_category_update", value, timestamp);
    }

    private byte[] phoneSignalPayload(String displayPhone, String event, String tier, long timestamp) throws Exception {
        ObjectNode value = mapper.createObjectNode();
        value.put("display_phone_number", displayPhone);
        value.put("event", event);
        value.put("max_daily_conversations_per_business", tier);
        return payload("phone_number_quality_update", value, timestamp);
    }

    private String signature(byte[] body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }

    private WhatsAppWebhookService.ProcessingSummary processTenant(Fixture f, UUID tenant, byte[] body) {
        return new TransactionTemplate(new DataSourceTransactionManager(f.source()))
            .execute(status -> f.tenantWebhook().process(tenant, signatureUnchecked(body, APP_SECRET), body));
    }

    private WhatsAppWebhookService.ProcessingSummary processShared(Fixture f, byte[] body) {
        return new TransactionTemplate(new DataSourceTransactionManager(f.source()))
            .execute(status -> f.sharedWebhook().process(signatureUnchecked(body, APP_SECRET), body));
    }

    private String signatureUnchecked(byte[] body, String secret) {
        try { return signature(body, secret); }
        catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    private void cleanup(Fixture f, UUID... tenants) {
        for (UUID tenant : tenants) {
            f.db().update("delete from whatsapp_phone_signal_webhook_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_template_signal_webhook_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_template_webhook_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_inbound_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_webhook_events where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_messages where tenant_id=?", tenant);
            f.db().update("delete from whatsapp_templates where tenant_id=?", tenant);
            f.db().update("delete from tenants where id=?", tenant);
        }
    }

    @Test void qualitySignalsArePersistedDeduplicatedAndMonotonic() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(30).getEpochSecond();
        try {
            settings(f.db(), tenant, APP_SECRET);
            UUID id = template(f.db(), tenant, "UTILITY");
            assertEquals(1, processTenant(f, tenant, qualityPayload("GREEN", "YELLOW", timestamp)).applied());
            assertEquals(1, processTenant(f, tenant, qualityPayload("GREEN", "YELLOW", timestamp)).duplicates());
            assertEquals(1, processTenant(f, tenant, qualityPayload("YELLOW", "RED", timestamp - 1)).ignored());
            assertEquals("YELLOW", f.db().queryForObject(
                "select provider_quality_score from whatsapp_templates where id=?", String.class, id));
            assertEquals(2, f.db().queryForObject("""
                select count(*) from whatsapp_template_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
            assertEquals(1, f.db().queryForObject("""
                select count(*) from whatsapp_template_signal_webhook_events
                where tenant_id=? and processing_status='IGNORED' and processing_reason='STALE_PROVIDER_TIMESTAMP'
                """, Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void unknownQualityScoreIsRejectedWithoutWritingAnEvent() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        try {
            settings(f.db(), tenant, APP_SECRET);
            template(f.db(), tenant, "UTILITY");
            ResponseStatusException invalid = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant, qualityPayload("GREEN", "PURPLE", Instant.now().minusSeconds(2).getEpochSecond())));
            assertEquals(HttpStatus.BAD_REQUEST, invalid.getStatusCode());
            assertEquals(0, f.db().queryForObject("""
                select count(*) from whatsapp_template_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void conflictingSignalReusingProviderTemplateTimestampIsRejected() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(20).getEpochSecond();
        try {
            settings(f.db(), tenant, APP_SECRET);
            UUID id = template(f.db(), tenant, "UTILITY");
            assertEquals(1, processTenant(f, tenant,
                qualityPayload("GREEN", "YELLOW", timestamp)).applied());

            ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant, qualityPayload("GREEN", "RED", timestamp)));
            assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
            assertEquals(1, f.db().queryForObject("""
                select count(*) from whatsapp_template_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
            assertEquals("YELLOW", f.db().queryForObject(
                "select provider_quality_score from whatsapp_templates where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void impendingCategoryChangeRemainsPendingUntilCompletedProviderEvent() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(20).getEpochSecond();
        try {
            settings(f.db(), tenant, APP_SECRET);
            UUID id = template(f.db(), tenant, "UTILITY");
            assertEquals(1, processTenant(f, tenant,
                pendingCategoryPayload("UTILITY", "MARKETING", timestamp, timestamp + 86_400)).applied());
            assertEquals("UTILITY", f.db().queryForObject(
                "select category from whatsapp_templates where id=?", String.class, id));
            assertEquals("MARKETING", f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, id));
            assertEquals(1, processTenant(f, tenant,
                completedCategoryPayload("UTILITY", "MARKETING", timestamp + 1)).applied());
            assertEquals("MARKETING", f.db().queryForObject(
                "select category from whatsapp_templates where id=?", String.class, id));
            assertNull(f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, id));

        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void staleCategoryCallbackCannotRestoreAnOlderPendingCategory() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(20).getEpochSecond();
        try {
            settings(f.db(), tenant, APP_SECRET);
            UUID id = template(f.db(), tenant, "UTILITY");
            assertEquals(1, processTenant(f, tenant,
                completedCategoryPayload("UTILITY", "MARKETING", timestamp + 1)).applied());
            assertEquals(1, processTenant(f, tenant,
                pendingCategoryPayload("MARKETING", "UTILITY", timestamp, timestamp + 86_400)).ignored());
            assertEquals("MARKETING", f.db().queryForObject(
                "select category from whatsapp_templates where id=?", String.class, id));
            assertNull(f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void sharedWabaQualitySignalFansOutOnlyToTenantsUsingTheVerifiedMetaApp() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        UUID tenantC = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(10).getEpochSecond();
        try {
            settings(f.db(), tenantA, APP_SECRET);
            settings(f.db(), tenantB, APP_SECRET);
            settings(f.db(), tenantC, OTHER_APP_SECRET);
            UUID templateA = template(f.db(), tenantA, "UTILITY");
            UUID templateB = template(f.db(), tenantB, "UTILITY");
            UUID templateC = template(f.db(), tenantC, "UTILITY");
            var result = processShared(f, qualityPayload("GREEN", "YELLOW", timestamp));
            assertEquals(2, result.applied());
            assertEquals("YELLOW", f.db().queryForObject(
                "select provider_quality_score from whatsapp_templates where id=?", String.class, templateA));
            assertEquals("YELLOW", f.db().queryForObject(
                "select provider_quality_score from whatsapp_templates where id=?", String.class, templateB));
            assertNull(f.db().queryForObject(
                "select provider_quality_score from whatsapp_templates where id=?", String.class, templateC));

            var categoryResult = processShared(f,
                pendingCategoryPayload("UTILITY", "MARKETING", timestamp + 1, timestamp + 86_401));
            assertEquals(2, categoryResult.applied());
            assertEquals("MARKETING", f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, templateA));
            assertEquals("MARKETING", f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, templateB));
            assertNull(f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, templateC));
        } finally {
            cleanup(f, tenantA, tenantB, tenantC);
        }
    }

    @Test void olderGraphTemplateSnapshotCannotOverwriteNewerCategoryWebhookObservation() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(20).getEpochSecond();
        try {
            settings(f.db(), tenant, APP_SECRET);
            f.db().update("update tenant_whatsapp_settings set enabled=true where tenant_id=?", tenant);
            UUID id = template(f.db(), tenant, "UTILITY");
            assertEquals(1, processTenant(f, tenant,
                pendingCategoryPayload("UTILITY", "MARKETING", timestamp, timestamp + 86_400)).applied());
            String tokenCiphertext = f.db().queryForObject(
                "select access_token_ciphertext from tenant_whatsapp_settings where tenant_id=?",
                String.class, tenant);
            WhatsAppTemplateService service = transactionalTemplateService(f);
            var older = new MetaWhatsAppCloudApi.ProviderTemplate("123456789012345", "fee_reminder", "en",
                "UTILITY", "APPROVED", 0, COMPONENTS, Instant.ofEpochSecond(timestamp - 1));
            service.syncFromProvider(tenant, List.of(older),
                new WhatsAppTemplateService.SyncSnapshot(WABA, "v27.0", tokenCiphertext, true, "CONNECTED"));
            assertEquals("UTILITY", f.db().queryForObject(
                "select category from whatsapp_templates where id=?", String.class, id));
            assertEquals("MARKETING", f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, id));

            var stillCurrent = new MetaWhatsAppCloudApi.ProviderTemplate("123456789012345", "fee_reminder", "en",
                "UTILITY", "APPROVED", 0, COMPONENTS, Instant.ofEpochSecond(timestamp + 1));
            service.syncFromProvider(tenant, List.of(stillCurrent),
                new WhatsAppTemplateService.SyncSnapshot(WABA, "v27.0", tokenCiphertext, true, "CONNECTED"));
            assertEquals("UTILITY", f.db().queryForObject(
                "select category from whatsapp_templates where id=?", String.class, id),
                "A newer snapshot that still reports the current category must not apply a scheduled change early.");
            assertEquals("MARKETING", f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, id));

            var newer = new MetaWhatsAppCloudApi.ProviderTemplate("123456789012345", "fee_reminder", "en",
                "MARKETING", "APPROVED", 0, COMPONENTS, Instant.ofEpochSecond(timestamp + 2));
            service.syncFromProvider(tenant, List.of(newer),
                new WhatsAppTemplateService.SyncSnapshot(WABA, "v27.0", tokenCiphertext, true, "CONNECTED"));
            assertEquals("MARKETING", f.db().queryForObject(
                "select category from whatsapp_templates where id=?", String.class, id));
            assertNull(f.db().queryForObject(
                "select pending_category from whatsapp_templates where id=?", String.class, id));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void phoneThroughputSignalsAreDeduplicatedAndStaleEventsIgnored() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        String displayPhone = "+1 (415) 555-0101";
        long timestamp = Instant.now().minusSeconds(30).getEpochSecond();
        try {
            settingsWithVerifiedPhone(f.db(), tenant, APP_SECRET, displayPhone);
            assertEquals(1, processTenant(f, tenant,
                phoneSignalPayload(displayPhone, "THROUGHPUT_UPGRADE", "TIER_2K", timestamp)).applied());
            assertEquals(1, processTenant(f, tenant,
                phoneSignalPayload(displayPhone, "THROUGHPUT_UPGRADE", "TIER_2K", timestamp)).duplicates());
            assertEquals(1, processTenant(f, tenant,
                phoneSignalPayload(displayPhone, "ONBOARDING", "TIER_250", timestamp - 1)).ignored());
            assertEquals(2, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
            assertEquals(1, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events
                where tenant_id=? and processing_status='IGNORED' and processing_reason='STALE_PROVIDER_TIMESTAMP'
                """, Integer.class, tenant));

            Map<String,Object> summary = new WhatsAppSettingsService(f.db(), cipher, null).get(tenant);
            assertEquals("CONNECTED", summary.get("connectionStatus"));
            assertEquals(false, summary.get("enabled"));
            assertEquals("THROUGHPUT_UPGRADE", summary.get("providerPhoneSignalEvent"));
            assertEquals("TIER_2K", summary.get("providerMessagingLimitTier"));
            assertEquals(cipher.fingerprint(tenant, WABA + "\n+14155550101"), f.db().queryForObject("""
                select phone_fingerprint from whatsapp_phone_signal_webhook_events
                where tenant_id=? and processing_status='PROCESSED'
                order by provider_timestamp desc limit 1
                """, String.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void unsupportedPhoneSignalEventAndTierAreRejectedWithoutPersistence() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        String displayPhone = "+1 415 555 0101";
        long timestamp = Instant.now().minusSeconds(5).getEpochSecond();
        try {
            settingsWithVerifiedPhone(f.db(), tenant, APP_SECRET, displayPhone);
            ResponseStatusException invalidEvent = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant, phoneSignalPayload(displayPhone, "LIMIT_CHANGE", "TIER_2K", timestamp)));
            assertEquals(HttpStatus.BAD_REQUEST, invalidEvent.getStatusCode());
            ResponseStatusException invalidTier = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant, phoneSignalPayload(displayPhone, "THROUGHPUT_UPGRADE", "TIER_1M", timestamp)));
            assertEquals(HttpStatus.BAD_REQUEST, invalidTier.getStatusCode());
            assertEquals(0, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void conflictingPhoneSignalAtSameProviderTimestampReturnsConflict() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        String displayPhone = "+1 415 555 0101";
        long timestamp = Instant.now().minusSeconds(10).getEpochSecond();
        try {
            settingsWithVerifiedPhone(f.db(), tenant, APP_SECRET, displayPhone);
            assertEquals(1, processTenant(f, tenant,
                phoneSignalPayload(displayPhone, "THROUGHPUT_UPGRADE", "TIER_2K", timestamp)).applied());
            ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant,
                    phoneSignalPayload(displayPhone, "THROUGHPUT_UPGRADE", "TIER_10K", timestamp)));
            assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
            assertEquals(1, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
            Map<String,Object> summary = new WhatsAppSettingsService(f.db(), cipher, null).get(tenant);
            assertEquals("TIER_2K", summary.get("providerMessagingLimitTier"));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void sharedWabaPhoneThroughputSignalRoutesToExactlyOneVerifiedTenant() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        UUID tenantC = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(10).getEpochSecond();
        try {
            settingsWithVerifiedPhone(f.db(), tenantA, APP_SECRET, "+1 (415) 555-0101");
            settingsWithVerifiedPhone(f.db(), tenantB, APP_SECRET, "+1 (415) 555-0102");
            settingsWithVerifiedPhone(f.db(), tenantC, OTHER_APP_SECRET, "+1 (415) 555-0103");
            var result = processShared(f,
                phoneSignalPayload("+1 415-555-0102", "THROUGHPUT_UPGRADE", "TIER_10K", timestamp));
            assertEquals(1, result.applied());
            assertEquals(0, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenantA));
            assertEquals(1, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenantB));
            assertEquals(0, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenantC));
        } finally {
            cleanup(f, tenantA, tenantB, tenantC);
        }
    }

    @Test void tenantSpecificPhoneSignalRejectsUnverifiedOrMismatchedDisplayNumber() throws Exception {
        Fixture f = fixture();
        UUID tenant = tenant(f.db());
        long timestamp = Instant.now().minusSeconds(5).getEpochSecond();
        try {
            settings(f.db(), tenant, APP_SECRET);
            ResponseStatusException unverified = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant,
                    phoneSignalPayload("+1 415 555 0101", "ONBOARDING", "TIER_50", timestamp)));
            assertEquals(HttpStatus.FORBIDDEN, unverified.getStatusCode());

            f.db().update("update tenant_whatsapp_settings set verified_phone_number=? where tenant_id=?",
                "+1 415 555 0102", tenant);
            ResponseStatusException mismatch = assertThrows(ResponseStatusException.class,
                () -> processTenant(f, tenant,
                    phoneSignalPayload("+1 415 555 0101", "ONBOARDING", "TIER_50", timestamp)));
            assertEquals(HttpStatus.FORBIDDEN, mismatch.getStatusCode());
            assertEquals(0, f.db().queryForObject("""
                select count(*) from whatsapp_phone_signal_webhook_events where tenant_id=?
                """, Integer.class, tenant));
        } finally {
            cleanup(f, tenant);
        }
    }

    @Test void normalizedWabaDisplayNumberIndexPreventsDuplicateTenantOwnership() throws Exception {
        Fixture f = fixture();
        UUID tenantA = tenant(f.db());
        UUID tenantB = tenant(f.db());
        try {
            settingsWithVerifiedPhone(f.db(), tenantA, APP_SECRET, "+1 (415) 555-0101");
            settings(f.db(), tenantB, APP_SECRET);
            assertThrows(DataIntegrityViolationException.class, () -> f.db().update("""
                update tenant_whatsapp_settings set verified_phone_number=? where tenant_id=?
                """, "+1-415-555-0101", tenantB));
        } finally {
            cleanup(f, tenantA, tenantB);
        }
    }

    private WhatsAppTemplateService transactionalTemplateService(Fixture f) {
        PlatformTransactionManager transactions = new DataSourceTransactionManager(f.source());
        ProxyFactory factory = new ProxyFactory(new WhatsAppTemplateService(f.db()));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (WhatsAppTemplateService) factory.getProxy();
    }
}
