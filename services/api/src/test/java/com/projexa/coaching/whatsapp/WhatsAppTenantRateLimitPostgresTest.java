package com.projexa.coaching.whatsapp;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppTenantRateLimitPostgresTest {
    private JdbcTemplate database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&url.contains("projexa_phase1")
            &&(url.contains("localhost")||url.contains("127.0.0.1")),
            "Rate-limit integration tests require the dedicated local projexa_phase1 database.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource dataSource=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
            .cleanDisabled(true).load().migrate();
        return new JdbcTemplate(dataSource);
    }

    private TransactionTemplate tx(JdbcTemplate db) {
        return new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource()));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """,UUID.class,"WhatsApp rate test "+suffix,"wa-rate-"+suffix,
            "wa-rate-"+suffix+"@example.test");
    }

    private WhatsAppTenantRateLimitService.Reservation reserve(TransactionTemplate tx,
            WhatsAppTenantRateLimitService service,UUID tenant,UUID token) {
        return tx.execute(status->service.reserve(tenant,token));
    }

    @Test void reservationsAreTenantScopedAndClaimTokenIdempotent() {
        JdbcTemplate db=database();UUID tenantA=tenant(db),tenantB=tenant(db);
        var tx=tx(db);var service=new WhatsAppTenantRateLimitService(db,2);
        try {
            UUID first=UUID.randomUUID(),second=UUID.randomUUID(),third=UUID.randomUUID();
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,reserve(tx,service,tenantA,first).outcome());
            assertEquals(WhatsAppTenantRateLimitService.Outcome.DUPLICATE,reserve(tx,service,tenantA,first).outcome());
            assertEquals(1,db.queryForObject("select reserved_count from whatsapp_dispatch_rate_limits where tenant_id=?",Integer.class,tenantA));
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,reserve(tx,service,tenantA,second).outcome());
            var throttled=reserve(tx,service,tenantA,third);
            assertEquals(WhatsAppTenantRateLimitService.Outcome.THROTTLED,throttled.outcome());
            assertNotNull(throttled.retryAt());
            assertTrue(throttled.retryAt().isAfter(Instant.now().minusSeconds(5)));
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,reserve(tx,service,tenantB,UUID.randomUUID()).outcome());
        } finally {
            db.update("delete from tenants where id in (?,?)",tenantA,tenantB);
        }
    }

    @Test void expiredWindowResetsCountAndAllowsAReservation() {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        var tx=tx(db);var service=new WhatsAppTenantRateLimitService(db,1);
        try {
            UUID first=UUID.randomUUID();
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,reserve(tx,service,tenant,first).outcome());
            db.update("update whatsapp_dispatch_rate_limits set window_started_at=now()-interval '2 minutes',reserved_count=1 where tenant_id=?",tenant);
            var next=reserve(tx,service,tenant,UUID.randomUUID());
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,next.outcome());
            assertEquals(1,next.reservedCount());
            assertEquals(1,db.queryForObject("select reserved_count from whatsapp_dispatch_rate_limits where tenant_id=?",Integer.class,tenant));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }

    @Test void concurrentReservationsNeverExceedTenantLimit() throws Exception {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        var service=new WhatsAppTenantRateLimitService(db,3);
        var tx=tx(db);int workers=8;
        ExecutorService executor=Executors.newFixedThreadPool(workers);
        CountDownLatch ready=new CountDownLatch(workers),start=new CountDownLatch(1);
        try {
            List<Future<WhatsAppTenantRateLimitService.Reservation>> futures=new ArrayList<>();
            for(int i=0;i<workers;i++) {
                UUID token=UUID.randomUUID();
                futures.add(executor.submit(()->{
                    ready.countDown();
                    if(!start.await(5,TimeUnit.SECONDS)) throw new TimeoutException("Reservation start gate timed out.");
                    return reserve(tx,service,tenant,token);
                }));
            }
            assertTrue(ready.await(5,TimeUnit.SECONDS));
            start.countDown();
            int allowed=0,throttled=0;
            for(var future:futures) {
                var result=future.get(10,TimeUnit.SECONDS);
                if(result.outcome()==WhatsAppTenantRateLimitService.Outcome.RESERVED)allowed++;
                if(result.outcome()==WhatsAppTenantRateLimitService.Outcome.THROTTLED)throttled++;
            }
            assertEquals(3,allowed);
            assertEquals(5,throttled);
            assertEquals(3,db.queryForObject("select reserved_count from whatsapp_dispatch_rate_limits where tenant_id=?",Integer.class,tenant));
        } finally {
            start.countDown();
            executor.shutdownNow();
            db.update("delete from tenants where id=?",tenant);
        }
    }

    @Test void oldReservationLedgerEntriesArePrunedPerTenant() {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        var tx=tx(db);var service=new WhatsAppTenantRateLimitService(db,1);
        try {
            UUID oldToken=UUID.randomUUID(),newToken=UUID.randomUUID();
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,reserve(tx,service,tenant,oldToken).outcome());
            db.update("update whatsapp_dispatch_rate_limit_reservations set reserved_at=now()-interval '3 minutes' where tenant_id=? and claim_token=?",tenant,oldToken);
            db.update("update whatsapp_dispatch_rate_limits set window_started_at=now()-interval '3 minutes',reserved_count=1 where tenant_id=?",tenant);
            assertEquals(1,db.queryForObject("select count(*) from whatsapp_dispatch_rate_limit_reservations where tenant_id=?",Integer.class,tenant));
            assertEquals(WhatsAppTenantRateLimitService.Outcome.RESERVED,reserve(tx,service,tenant,newToken).outcome());
            assertEquals(0,db.queryForObject("select count(*) from whatsapp_dispatch_rate_limit_reservations where tenant_id=? and claim_token=?",Integer.class,tenant,oldToken));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }
}
