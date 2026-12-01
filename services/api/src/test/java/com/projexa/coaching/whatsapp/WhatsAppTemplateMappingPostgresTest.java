package com.projexa.coaching.whatsapp;

import org.flywaydb.core.Flyway;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppTemplateMappingPostgresTest {
    private JdbcTemplate database() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && url.contains("projexa_phase1")
                        && (url.contains("localhost") || url.contains("127.0.0.1")),
                "Mapping integration tests require the dedicated local projexa_phase1 database.");
        String username = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        Flyway.configure().dataSource(url, username, password).locations("classpath:db/migration")
                .cleanDisabled(true).load().migrate();
        return new JdbcTemplate(new DriverManagerDataSource(url, username, password));
    }

    private UUID createTenant(JdbcTemplate db) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return db.queryForObject("""
                insert into tenants(name,slug,status,timezone,contact_email)
                values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
                """, UUID.class, "WhatsApp mapping test " + suffix, "wa-mapping-" + suffix,
                "wa-mapping-" + suffix + "@example.test");
    }

    private UUID createTemplate(JdbcTemplate db, UUID tenant, String components, int expected) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return db.queryForObject("""
                insert into whatsapp_templates(tenant_id,template_name,template_language,category,
                    expected_variable_count,provider_status,components_json)
                values(?,?,'en','UTILITY',?,'APPROVED',?::jsonb) returning id
                """, UUID.class, tenant, "mapping_" + suffix, expected, components);
    }

    private String componentFixture() {
        return """
                [{"type":"HEADER","text":"Hi {{1}}"},
                 {"type":"BODY","text":"Balance {{1}} due {{2}}"},
                 {"type":"BUTTONS","buttons":[{"type":"URL","text":"Pay","url":"https://example.test/{{1}}"}]}]
                """;
    }

    @Test void persistsValidatedMappingAndReadsItBackFromPostgres() throws Exception {
        JdbcTemplate db = database();
        UUID tenant = createTenant(db);
        try {
            UUID template = createTemplate(db, tenant, componentFixture(), 4);
            Map<String,String> mapping = Map.of(
                    "HEADER_1","student_name", "BODY_1","balance",
                    "BODY_2","due_date", "BUTTON_0_URL_1","payment_url");
            WhatsAppTemplateService service = new WhatsAppTemplateService(db);
            Map<String,Object> result = service.saveVariableMapping(tenant, template, mapping);
            assertEquals(4, result.get("mappedCount"));
            assertEquals(Boolean.TRUE, result.get("complete"));
            String persisted = db.queryForObject(
                    "select variable_mapping_json::text from whatsapp_templates where tenant_id=? and id=?",
                    String.class, tenant, template);
            Map<String,String> persistedMapping = new ObjectMapper().readValue(
                    persisted, new TypeReference<Map<String,String>>() {});
            assertEquals("due_date", persistedMapping.get("BODY_2"));
            assertEquals("payment_url", persistedMapping.get("BUTTON_0_URL_1"));
        } finally {
            db.update("delete from tenants where id=?", tenant);
        }
    }

    @Test void rejectsUnsupportedSlotAndLogicalKeyWithoutPersisting() {
        JdbcTemplate db = database();
        UUID tenant = createTenant(db);
        try {
            UUID template = createTemplate(db, tenant, componentFixture(), 4);
            WhatsAppTemplateService service = new WhatsAppTemplateService(db);
            assertThrows(IllegalArgumentException.class,
                    () -> service.saveVariableMapping(tenant, template, Map.of("BODY_3","student_name")));
            assertThrows(IllegalArgumentException.class,
                    () -> service.saveVariableMapping(tenant, template, Map.of("BODY_1","Student Name")));
            assertEquals("{}", db.queryForObject(
                    "select variable_mapping_json::text from whatsapp_templates where tenant_id=? and id=?",
                    String.class, tenant, template));
        } finally {
            db.update("delete from tenants where id=?", tenant);
        }
    }

    @Test void rejectsComponentSlotCountMismatchWithoutPersisting() {
        JdbcTemplate db = database();
        UUID tenant = createTenant(db);
        try {
            UUID template = createTemplate(db, tenant, "[{\"type\":\"BODY\",\"text\":\"{{1}}\"}]", 2);
            WhatsAppTemplateService service = new WhatsAppTemplateService(db);
            assertThrows(IllegalArgumentException.class,
                    () -> service.saveVariableMapping(tenant, template, Map.of("BODY_1","student_name")));
            assertEquals("{}", db.queryForObject(
                    "select variable_mapping_json::text from whatsapp_templates where tenant_id=? and id=?",
                    String.class, tenant, template));
        } finally {
            db.update("delete from tenants where id=?", tenant);
        }
    }

    @Test void tenantMismatchReturnsNotFoundAndLeavesMappingUnchanged() {
        JdbcTemplate db = database();
        UUID tenant = createTenant(db);
        try {
            UUID template = createTemplate(db, tenant, "[{\"type\":\"BODY\",\"text\":\"{{1}}\"}]", 1);
            WhatsAppTemplateService service = new WhatsAppTemplateService(db);
            assertThrows(IllegalArgumentException.class,
                    () -> service.saveVariableMapping(UUID.randomUUID(), template, Map.of("BODY_1","student_name")));
            assertEquals("{}", db.queryForObject(
                    "select variable_mapping_json::text from whatsapp_templates where tenant_id=? and id=?",
                    String.class, tenant, template));
        } finally {
            db.update("delete from tenants where id=?", tenant);
        }
    }
}