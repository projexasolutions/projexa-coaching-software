package com.projexa.coaching.tenancy.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.exceptions.ApiException;
import com.projexa.coaching.common.tenant.TenantContextHolder;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class InstituteSetupStateTransitionPostgresTest {
    private record Database(DataSource source, JdbcTemplate jdbc, PlatformTransactionManager transactions) {}

    private Database database() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && url.contains("projexa_phase1")
            && (url.contains("localhost") || url.contains("127.0.0.1")),
            "Institute setup state-transition test requires the dedicated PostgreSQL CI database.");
        String username = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        DataSource source = new DriverManagerDataSource(url, username, password);
        Flyway.configure().dataSource(source).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(source, new JdbcTemplate(source), new DataSourceTransactionManager(source));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        UUID tenant = db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """, UUID.class, "Setup state transition " + suffix, "setup-state-" + suffix,
            "setup-state-" + suffix + "@example.test");
        db.update("""
            insert into institute_setup_profiles(tenant_id,setup_status)
            values(?,'CONFIGURING')
            """, tenant);
        return tenant;
    }

    private InstituteSetupController transactionalController(Database database) {
        InstituteSetupController target = new InstituteSetupController(database.jdbc(), new ObjectMapper());
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(
            database.transactions(), new AnnotationTransactionAttributeSource()));
        return (InstituteSetupController) factory.getProxy();
    }

    private void awaitProfileLockWait(JdbcTemplate db) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer blocked = db.queryForObject("""
                select count(*)
                from pg_stat_activity a
                where a.datname=current_database()
                  and a.wait_event_type='Lock'
                  and cardinality(pg_blocking_pids(a.pid)) > 0
                  and lower(a.query) like '%select setup_status from institute_setup_profiles%'
                """, Integer.class);
            if (blocked != null && blocked > 0) return;
            Thread.sleep(25);
        }
        fail("GO_LIVE progress did not wait for the setup-profile row lock.");
    }

    @Test
    void goLiveWaitsForConcurrentSetupProgressAndRejectsTheCommittedNonReviewState() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        UUID tenant = tenant(db);
        InstituteSetupController controller = transactionalController(database);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection stateWriter = database.source().getConnection()) {
            stateWriter.setAutoCommit(false);
            try (PreparedStatement lock = stateWriter.prepareStatement("""
                select setup_status from institute_setup_profiles where tenant_id=? for update
                """)) {
                lock.setObject(1, tenant);
                try (var rows = lock.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals("CONFIGURING", rows.getString(1));
                }
            }

            Future<?> goLive = executor.submit(() -> {
                TenantContextHolder.set(tenant);
                try {
                    controller.progress(Map.of("status", "GO_LIVE"));
                } finally {
                    TenantContextHolder.clear();
                }
            });

            awaitProfileLockWait(db);
            stateWriter.commit();

            ExecutionException failure = assertThrows(ExecutionException.class,
                () -> goLive.get(5, TimeUnit.SECONDS));
            assertInstanceOf(ApiException.class, failure.getCause());
            assertEquals("CONFIGURING", db.queryForObject(
                "select setup_status from institute_setup_profiles where tenant_id=?",
                String.class, tenant));
            assertNull(db.queryForObject(
                "select go_live_at from institute_setup_profiles where tenant_id=?",
                java.sql.Timestamp.class, tenant));
        } finally {
            executor.shutdownNow();
            db.update("delete from institute_setup_profiles where tenant_id=?", tenant);
            db.update("delete from tenants where id=?", tenant);
        }
    }

    @Test
    void profileUpdateWaitsForGoLiveEvaluationSetupProfileLock() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        UUID tenant = tenant(db);
        InstituteSetupController controller = transactionalController(database);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String updatedName = "Updated setup profile " + suffix;
        String updatedSlug = "updated-setup-" + suffix;
        try (Connection stateWriter = database.source().getConnection()) {
            stateWriter.setAutoCommit(false);
            try (PreparedStatement lock = stateWriter.prepareStatement("""
                select setup_status from institute_setup_profiles where tenant_id=? for update
                """)) {
                lock.setObject(1, tenant);
                try (var rows = lock.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals("CONFIGURING", rows.getString(1));
                }
            }

            Future<?> update = executor.submit(() -> {
                TenantContextHolder.set(tenant);
                try {
                    controller.updateProfile(Map.of(
                        "instituteName", updatedName,
                        "slug", updatedSlug,
                        "instituteType", "OTHER"));
                } finally {
                    TenantContextHolder.clear();
                }
            });

            awaitProfileLockWait(db);
            stateWriter.commit();
            update.get(5, TimeUnit.SECONDS);

            assertEquals(updatedName, db.queryForObject(
                "select name from tenants where id=?", String.class, tenant));
            assertEquals(updatedSlug, db.queryForObject(
                "select slug from tenants where id=?", String.class, tenant));
            assertEquals("OTHER", db.queryForObject(
                "select institute_type from institute_setup_profiles where tenant_id=?",
                String.class, tenant));
        } finally {
            executor.shutdownNow();
            db.update("delete from institute_setup_profiles where tenant_id=?", tenant);
            db.update("delete from tenants where id=?", tenant);
        }
    }

}
