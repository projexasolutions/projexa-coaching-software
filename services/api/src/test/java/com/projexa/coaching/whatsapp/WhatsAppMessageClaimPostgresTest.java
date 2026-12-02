package com.projexa.coaching.whatsapp;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WhatsAppMessageClaimPostgresTest {
    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    private JdbcTemplate database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&url.contains("projexa_phase1")
            &&(url.contains("localhost")||url.contains("127.0.0.1")),
            "Claim integration tests require the dedicated local projexa_phase1 database.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        Flyway.configure().dataSource(url,username,password).locations("classpath:db/migration")
            .cleanDisabled(true).load().migrate();
        return new JdbcTemplate(new DriverManagerDataSource(url,username,password));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("""
            insert into tenants(name,slug,status,timezone,contact_email)
            values(?,?,'ACTIVE','Asia/Kolkata',?) returning id
            """,UUID.class,"WhatsApp claim test "+suffix,"wa-claim-"+suffix,"wa-claim-"+suffix+"@example.test");
    }

    private UUID message(JdbcTemplate db,UUID tenant) throws Exception {
        String recipient="+919876543210",parameters="{}";
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(parameters.getBytes(StandardCharsets.UTF_8)));
        String key="claim-test-"+UUID.randomUUID();
        UUID id=UUID.randomUUID();
        db.update("""
            insert into whatsapp_messages(id,tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
                template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,status)
            values(?, ?, null, ?, ?, 'claim_test','en',?,?,?,'PENDING_POLICY')
            """,id,tenant,cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),
            cipher.encrypt(tenant,parameters),digest,key);
        return id;
    }

    @Test void claimsDueRowsWithDistinctTokensAndRejectsStaleTokenTransition() throws Exception {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        try {
            UUID first=message(db,tenant),second=message(db,tenant);
            WhatsAppMessageClaimService claims=new WhatsAppMessageClaimService(db);
            Optional<WhatsAppMessageClaimService.ClaimedMessage> a=claims.claimNext();
            Optional<WhatsAppMessageClaimService.ClaimedMessage> b=claims.claimNext();
            assertTrue(a.isPresent());assertTrue(b.isPresent());
            assertNotEquals(a.get().id(),b.get().id());
            assertNotEquals(a.get().claimToken(),b.get().claimToken());
            assertEquals(1,a.get().attemptCount());assertEquals(1,b.get().attemptCount());
            assertEquals("PROCESSING",db.queryForObject("select status from whatsapp_messages where id=?",String.class,a.get().id()));
            assertTrue(claims.isClaimCurrent(a.get().id(),tenant,a.get().claimToken()));
            assertFalse(claims.transition(a.get().id(),UUID.randomUUID(),"SENT",null,"provider-id",null));
            assertTrue(claims.transition(a.get().id(),a.get().claimToken(),"SENT",null,"provider-id",null));
            assertEquals("SENT",db.queryForObject("select status from whatsapp_messages where id=?",String.class,a.get().id()));
            assertFalse(claims.isClaimCurrent(a.get().id(),tenant,a.get().claimToken()));
            assertNull(db.queryForObject("select claim_token from whatsapp_messages where id=?",UUID.class,a.get().id()));
            assertEquals("PROCESSING",db.queryForObject("select status from whatsapp_messages where id=?",String.class,second));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }

    @Test void staleProcessingClaimsAreDeadLetteredAndNotRequeued() throws Exception {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        try {
            UUID id=message(db,tenant);
            WhatsAppMessageClaimService claims=new WhatsAppMessageClaimService(db);
            var claimed=claims.claimNext().orElseThrow();
            db.update("update whatsapp_messages set claimed_at=now()-interval '1 hour' where id=? and claim_token=?",id,claimed.claimToken());
            assertEquals(1,claims.deadLetterStaleClaims(Instant.now().minusSeconds(600)));
            assertEquals("DEAD_LETTER",db.queryForObject("select status from whatsapp_messages where id=?",String.class,id));
            assertNull(db.queryForObject("select claim_token from whatsapp_messages where id=?",UUID.class,id));
            assertTrue(claims.claimNext().isEmpty());
        } finally { db.update("delete from tenants where id=?",tenant); }
    }

    @Test void dueTimeAndAttemptLimitAreEnforced() throws Exception {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        try {
            UUID future=message(db,tenant),maxed=message(db,tenant);
            db.update("update whatsapp_messages set status='RETRY_WAIT',next_attempt_at=now()+interval '1 day' where id=?",future);
            db.update("update whatsapp_messages set attempt_count=5,status='RETRY_WAIT',next_attempt_at=now() where id=?",maxed);
            WhatsAppMessageClaimService claims=new WhatsAppMessageClaimService(db);
            assertTrue(claims.claimNext().isEmpty());
            assertEquals("RETRY_WAIT",db.queryForObject("select status from whatsapp_messages where id=?",String.class,future));
            assertEquals("RETRY_WAIT",db.queryForObject("select status from whatsapp_messages where id=?",String.class,maxed));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }

    @Test void rateLimitDeferralReleasesClaimAndDoesNotConsumeAttempt() throws Exception {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        try {
            UUID id=message(db,tenant);
            WhatsAppMessageClaimService claims=new WhatsAppMessageClaimService(db);
            var claimed=claims.claimNext().orElseThrow();
            Instant retry=Instant.now().plusSeconds(60);
            assertTrue(claims.deferRateLimited(id,tenant,claimed.claimToken(),retry));
            assertEquals("RETRY_WAIT",db.queryForObject("select status from whatsapp_messages where id=?",String.class,id));
            assertEquals(0,db.queryForObject("select attempt_count from whatsapp_messages where id=?",Integer.class,id));
            assertNull(db.queryForObject("select claim_token from whatsapp_messages where id=?",UUID.class,id));
            assertFalse(claims.isClaimCurrent(id,tenant,claimed.claimToken()));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }

    @Test void financeLockDeferralReleasesClaimWithoutConsumingAttemptBudget() throws Exception {
        JdbcTemplate db=database();UUID tenant=tenant(db);
        try {
            UUID id=message(db,tenant);
            WhatsAppMessageClaimService claims=new WhatsAppMessageClaimService(db);
            var claimed=claims.claimNext().orElseThrow();
            Instant retry=Instant.now().plusSeconds(15);
            assertTrue(claims.deferFinanceLockContention(id,tenant,claimed.claimToken(),retry));
            assertEquals("RETRY_WAIT",db.queryForObject("select status from whatsapp_messages where id=?",String.class,id));
            assertEquals(0,db.queryForObject("select attempt_count from whatsapp_messages where id=?",Integer.class,id));
            assertEquals("FINANCE_INVOICE_LOCK_TIMEOUT",db.queryForObject("select last_error from whatsapp_messages where id=?",String.class,id));
            assertNull(db.queryForObject("select claim_token from whatsapp_messages where id=?",UUID.class,id));
            assertFalse(claims.isClaimCurrent(id,tenant,claimed.claimToken()));
        } finally { db.update("delete from tenants where id=?",tenant); }
    }
}
