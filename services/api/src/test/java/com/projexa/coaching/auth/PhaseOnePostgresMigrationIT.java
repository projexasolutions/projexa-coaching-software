package com.projexa.coaching.auth;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class PhaseOnePostgresMigrationIT {
    @Test
    void allMigrationsIncludingPhaseOneAuthMigrationsApplyToFreshPostgres() {
        String jdbcUrl = System.getenv("PHASE1_MIGRATION_TEST_DATABASE_URL");
        String username = System.getenv("PHASE1_MIGRATION_TEST_DATABASE_USERNAME");
        String password = System.getenv("PHASE1_MIGRATION_TEST_DATABASE_PASSWORD");
        PostgreSQLContainer<?> container = null;

        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            container = new PostgreSQLContainer<>("postgres:17-alpine")
                .withDatabaseName("projexa_phase1")
                .withUsername("projexa")
                .withPassword("integration-test-only");
            container.start();
            jdbcUrl = container.getJdbcUrl();
            username = container.getUsername();
            password = container.getPassword();
        }

        try {
            Flyway flyway = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();

            var result = flyway.migrate();

            assertTrue(result.success);
            assertTrue(flyway.info().applied().length >= 61);
            assertEquals("61", flyway.info().current().getVersion().getVersion());

            try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password);
                 Statement statement = connection.createStatement()) {
                assertTrue(tableExists(statement, "institute_signup_verifications"));
                assertTrue(tableExists(statement, "account_invitations"));
                assertTrue(tableExists(statement, "password_reset_tokens"));
                assertTrue(columnExists(statement, "account_invitations", "revoked_at"));
                assertTrue(permissionExists(statement, "users.manage"));
                assertTrue(permissionExists(statement, "roles.manage"));
            }
        } catch (Exception exception) {
            fail("Could not verify Phase 1 schema after Flyway migration", exception);
        } finally {
            if (container != null) {
                container.stop();
            }
        }
    }

    private boolean tableExists(Statement statement, String table) throws Exception {
        try (var result = statement.executeQuery(
            "select exists(select 1 from information_schema.tables where table_schema='public' and table_name='" + table + "')")) {
            result.next();
            return result.getBoolean(1);
        }
    }

    private boolean columnExists(Statement statement, String table, String column) throws Exception {
        try (var result = statement.executeQuery(
            "select exists(select 1 from information_schema.columns where table_schema='public' and table_name='" + table + "' and column_name='" + column + "')")) {
            result.next();
            return result.getBoolean(1);
        }
    }

    private boolean permissionExists(Statement statement, String code) throws Exception {
        try (var result = statement.executeQuery(
            "select exists(select 1 from permissions where code='" + code + "')")) {
            result.next();
            return result.getBoolean(1);
        }
    }
}
