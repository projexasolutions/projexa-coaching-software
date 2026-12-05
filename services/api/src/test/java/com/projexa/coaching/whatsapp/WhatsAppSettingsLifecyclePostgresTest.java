package com.projexa.coaching.whatsapp;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

class WhatsAppSettingsLifecyclePostgresTest {
    private record Database(DataSource source, JdbcTemplate jdbc, PlatformTransactionManager transactions) {}

    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    private Database database() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && url.contains("projexa_phase1")
            && (url.contains("localhost") || url.contains("127.0.0.1")),
            "WhatsApp settings lifecycle test requires the dedicated PostgreSQL CI database.");
        String username = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        DataSource source = new DriverManagerDataSource(url, username, password);
        Flyway.configure().dataSource(source).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(source, new JdbcTemplate(source), new DataSourceTransactionManager(source));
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
            """, UUID.class, "WhatsApp settings lifecycle " + suffix, "wa-settings-" + suffix,
            "wa-settings-" + suffix + "@example.test");
    }

    private void settings(JdbcTemplate db, UUID tenant) {
        db.update("""
            insert into tenant_whatsapp_settings(
                tenant_id,phone_number_id,business_account_id,graph_api_version,
                access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,
                enabled,connection_status)
            values(?,?,'987654321','v23.0',?,?,?,false,'CONNECTED')
            """, tenant, phoneNumberId(tenant),
            cipher.encrypt(tenant, "sample-access-token-not-a-real-credential"),
            cipher.encrypt(tenant, "01234567890123456789012345678901"),
            cipher.encrypt(tenant, "settings-verify-token"));
    }

    private WhatsAppSettingsService service(Database database) {
        WhatsAppSettingsService target = new WhatsAppSettingsService(
            database.jdbc(), cipher, mock(MetaWhatsAppCloudApi.class));
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(
            database.transactions(), new AnnotationTransactionAttributeSource()));
        return (WhatsAppSettingsService) factory.getProxy();
    }

    private void awaitTenantLockWait(JdbcTemplate db) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer blocked = db.queryForObject("""
                select count(*)
                from pg_stat_activity a
                where a.datname=current_database()
                  and a.wait_event_type='Lock'
                  and cardinality(pg_blocking_pids(a.pid)) > 0
                  and lower(a.query) like '%select status from tenants%'
                """, Integer.class);
            if (blocked != null && blocked > 0) return;
            Thread.sleep(25);
        }
        fail("Settings save did not wait on the tenant lifecycle row lock.");
    }

    @Test
    void settingsSaveWaitsForTenantSuspensionAndRejectsAfterItCommits() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        UUID tenant = tenant(db);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            settings(db, tenant);
            try (Connection suspension = database.source().getConnection()) {
                suspension.setAutoCommit(false);
                try (PreparedStatement update = suspension.prepareStatement(
                    "update tenants set status='SUSPENDED' where id=?")) {
                    update.setObject(1, tenant);
                    assertEquals(1, update.executeUpdate());
                }

                Future<Map<String,Object>> save = executor.submit(() -> service(database).save(tenant,
                    new WhatsAppSettingsService.SettingsRequest(
                        phoneNumberId(tenant), "987654321", "v23.0", "", "", "", true)));

                awaitTenantLockWait(db);
                suspension.commit();

                ExecutionException failure = assertThrows(ExecutionException.class,
                    () -> save.get(5, TimeUnit.SECONDS));
                assertInstanceOf(IllegalArgumentException.class, failure.getCause());
                assertEquals("SUSPENDED", db.queryForObject(
                    "select status from tenants where id=?", String.class, tenant));
                assertFalse(db.queryForObject(
                    "select enabled from tenant_whatsapp_settings where tenant_id=?", Boolean.class, tenant));
                assertEquals("CONNECTED", db.queryForObject(
                    "select connection_status from tenant_whatsapp_settings where tenant_id=?", String.class, tenant));
            }
        } finally {
            executor.shutdownNow();
            db.update("delete from tenants where id=?", tenant);
        }
    }
}
