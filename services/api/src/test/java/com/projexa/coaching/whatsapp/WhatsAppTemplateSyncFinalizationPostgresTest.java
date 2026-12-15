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
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppTemplateSyncFinalizationPostgresTest {
    private record Database(JdbcTemplate jdbc,PlatformTransactionManager transactions) {}
    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&url.contains("projexa_phase1")&&(url.contains("localhost")||url.contains("127.0.0.1")),
            "Template-sync finalization tests require the dedicated PostgreSQL 17 CI database.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource ds=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(new JdbcTemplate(ds),new DataSourceTransactionManager(ds));
    }
    private WhatsAppTemplateService service(Database database) {
        WhatsAppTemplateService target=new WhatsAppTemplateService(database.jdbc());
        ProxyFactory factory=new ProxyFactory(target);factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(database.transactions(),new AnnotationTransactionAttributeSource()));
        return (WhatsAppTemplateService)factory.getProxy();
    }
    private String phoneNumberId(UUID tenant) {
        return "9" + String.format("%018d",
            Long.remainderUnsigned(tenant.getLeastSignificantBits(), 1_000_000_000_000_000_000L));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        UUID id=db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """,UUID.class,"Template sync finalization "+suffix,"template-sync-"+suffix,"template-sync-"+suffix+"@example.test");
        db.update("""
            insert into tenant_whatsapp_settings(tenant_id,phone_number_id,business_account_id,graph_api_version,
                access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,enabled,connection_status)
            values(?, ?, '12345678902','v27.0','cipher-token-fixture','cipher-app-fixture',
                'cipher-verify-fixture',true,'CONNECTED')
            """,id,phoneNumberId(id));
        return id;
    }
    private WhatsAppTemplateService.SyncSnapshot snapshot() {
        return new WhatsAppTemplateService.SyncSnapshot("12345678902","v27.0","cipher-token-fixture",true,"CONNECTED");
    }
    private MetaWhatsAppCloudApi.ProviderTemplate providerTemplate() {
        return new MetaWhatsAppCloudApi.ProviderTemplate("meta_template_123","fee_reminder","en","UTILITY","APPROVED",0,"[{\"type\":\"BODY\",\"text\":\"Fee reminder\"}]");
    }
    private int templateCount(JdbcTemplate db,UUID tenant) {
        return db.queryForObject("select count(*) from whatsapp_templates where tenant_id=?",Integer.class,tenant);
    }
    @Test void suspendedTenantCannotApplyProviderResultsReturnedAfterSuspension() {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        try {
            db.update("update tenants set status='SUSPENDED' where id=?",tenant);
            assertThrows(IllegalStateException.class,()->service(database).syncFromProvider(tenant,List.of(providerTemplate()),snapshot()));
            assertEquals(0,templateCount(db,tenant));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }
    @Test void changedWabaConfigurationCannotApplyStaleProviderResults() {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        try {
            db.update("""
                update tenant_whatsapp_settings set business_account_id='12345678903',enabled=false,
                    connection_status='NOT_TESTED' where tenant_id=?
                """,tenant);
            assertThrows(IllegalStateException.class,()->service(database).syncFromProvider(tenant,List.of(providerTemplate()),snapshot()));
            assertEquals(0,templateCount(db,tenant));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }
    @Test void unchangedActiveConfigurationAppliesCompleteProviderSnapshot() {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        try {
            WhatsAppTemplateService.SyncSummary summary=service(database).syncFromProvider(tenant,List.of(providerTemplate()),snapshot());
            assertEquals(1,summary.synced());assertEquals(0,summary.skipped());assertEquals(1,templateCount(db,tenant));
            assertEquals("APPROVED",db.queryForObject("""
                select provider_status from whatsapp_templates where tenant_id=? and template_name='fee_reminder' and template_language='en'
                """,String.class,tenant));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }
}
