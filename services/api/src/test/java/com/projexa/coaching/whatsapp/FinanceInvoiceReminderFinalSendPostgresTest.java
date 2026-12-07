package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FinanceInvoiceReminderFinalSendPostgresTest {
    private record Database(DataSource dataSource, JdbcTemplate jdbc) {}
    private record HomeworkFixture(UUID student,UUID batch,UUID alternateBatch,UUID assignment,
                                   java.time.LocalDateTime dueAt) {}

    private final WhatsAppCredentialCipher cipher =
        new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private static final String WEBHOOK_APP_SECRET = "01234567890123456789012345678901";

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Finance final-send concurrency tests require PostgreSQL in CI.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource ds=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(ds,new JdbcTemplate(ds));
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
            """,UUID.class,"Finance final-send "+suffix,"finance-final-"+suffix,"finance-final-"+suffix+"@example.test");
        db.update("""
            insert into tenant_whatsapp_settings(tenant_id,phone_number_id,business_account_id,graph_api_version,
                access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,enabled,connection_status)
            values(?, ?, '12345678902','v27.0','test-token-cipher','test-app-secret-cipher',
                'test-verify-token-cipher',true,'CONNECTED')
            """,id,phoneNumberId(id));
        db.update("""
            insert into whatsapp_templates(tenant_id,template_name,template_language,category,
                expected_variable_count,provider_status,components_json,variable_mapping_json)
            values(?,'fee_reminder','en','UTILITY',0,'APPROVED','[]'::jsonb,'{}'::jsonb)
            """,id);
        return id;
    }

    private UUID student(JdbcTemplate db,UUID tenant) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("""
            insert into students(tenant_id,admission_number,first_name,phone,status)
            values(?,?,?,'+919876543210','ACTIVE') returning id
            """,UUID.class,tenant,"final-"+suffix,"Final Send Student");
    }


    private HomeworkFixture homeworkFixture(JdbcTemplate db,UUID tenant) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        UUID student=student(db,tenant);
        UUID year=db.queryForObject("""
            insert into academic_years(tenant_id,name,start_date,end_date,status)
            values(?,?,current_date,current_date+365,'ACTIVE') returning id
            """,UUID.class,tenant,"Homework Year "+suffix);
        UUID classId=db.queryForObject("insert into classes(tenant_id,name,active) values(?,?,true) returning id",
            UUID.class,tenant,"Homework Class "+suffix);
        UUID batch=db.queryForObject("""
            insert into batches(tenant_id,academic_year_id,class_id,name,status)
            values(?,?,?,?,'ACTIVE') returning id
            """,UUID.class,tenant,year,classId,"Homework Batch "+suffix);
        UUID alternateBatch=db.queryForObject("""
            insert into batches(tenant_id,academic_year_id,class_id,name,status)
            values(?,?,?,?,'ACTIVE') returning id
            """,UUID.class,tenant,year,classId,"Homework Alternate "+suffix);
        db.update("""
            insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status)
            values(?,?,?,?,?,'ACTIVE')
            """,tenant,student,year,classId,batch);
        java.time.LocalDateTime dueAt=java.time.LocalDateTime.now().plusDays(2).withNano(0);
        UUID assignment=UUID.randomUUID();
        db.update("insert into assignments(id,tenant_id,batch_id,title,due_at) values(?,?,?,?,?)",
            assignment,tenant,batch,"Homework "+suffix,dueAt);
        return new HomeworkFixture(student,batch,alternateBatch,assignment,dueAt);
    }

    private WhatsAppMessageClaimService.ClaimedMessage messageWithHomework(
            JdbcTemplate db,UUID tenant,HomeworkFixture homework) throws Exception {
        UUID id=UUID.randomUUID(),token=UUID.randomUUID();
        String recipient="+919876543210",parameters="{}";
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(parameters.getBytes(StandardCharsets.UTF_8)));
        String recipientHash=cipher.fingerprint(tenant,recipient),recipientCipher=cipher.encrypt(tenant,recipient);
        String parametersCipher=cipher.encrypt(tenant,parameters);
        db.update("""
            insert into whatsapp_messages(id,tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
                template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,
                status,attempt_count,claimed_at,claim_token,recipient_owner_type,recipient_student_id,
                assignment_id,assignment_batch_id,assignment_due_at)
            values(?,?,null,?,?, 'fee_reminder','en',?,?,?,'PROCESSING',1,now(),?,'STUDENT',?,?,?,?)
            """,id,tenant,recipientHash,recipientCipher,parametersCipher,digest,
            "homework-final-send-"+UUID.randomUUID(),token,homework.student(),homework.assignment(),
            homework.batch(),homework.dueAt());
        return new WhatsAppMessageClaimService.ClaimedMessage(id,tenant,null,recipientHash,recipientCipher,
            "fee_reminder","en",parametersCipher,digest,1,token,null,null,null,null,"STUDENT",
            homework.student(),null,homework.assignment(),homework.batch(),homework.dueAt());
    }

    private UUID invoice(JdbcTemplate db,UUID tenant,UUID student) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("""
            insert into invoices(tenant_id,student_id,invoice_number,amount,paid_amount,due_date,status)
            values(?,?,?,500,0,?,'UNPAID') returning id
            """,UUID.class,tenant,student,"FINAL-"+suffix,LocalDate.now());
    }

    private WhatsAppMessageClaimService.ClaimedMessage message(
            JdbcTemplate db,UUID tenant,UUID invoice) throws Exception {
        UUID id=UUID.randomUUID(),token=UUID.randomUUID();
        String recipient="+919876543210",parameters="{}";
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(parameters.getBytes(StandardCharsets.UTF_8)));
        db.update("""
            insert into whatsapp_messages(id,tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
                template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,
                status,attempt_count,claimed_at,claim_token,invoice_id,reminder_kind,reminder_date,days_overdue,
                recipient_owner_type)
            values(?,?,null,?,?, 'fee_reminder','en',?,?,?,'PROCESSING',1,now(),?,?,'DUE',current_date,0,'PAYLOAD_PATH')
            """,id,tenant,cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),
            cipher.encrypt(tenant,parameters),digest,"final-send-"+UUID.randomUUID(),token,invoice);
        return new WhatsAppMessageClaimService.ClaimedMessage(id,tenant,null,
            cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),"fee_reminder","en",
            cipher.encrypt(tenant,parameters),digest,1,token,invoice,"DUE",LocalDate.now(),0,
            "PAYLOAD_PATH",null,null);
    }

    private WhatsAppMessageClaimService.ClaimedMessage messageWithoutInvoice(
            JdbcTemplate db,UUID tenant) throws Exception {
        UUID id=UUID.randomUUID(),token=UUID.randomUUID();
        String recipient="+919876543210",parameters="{}";
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(parameters.getBytes(StandardCharsets.UTF_8)));
        String recipientHash=cipher.fingerprint(tenant,recipient);
        String recipientCipher=cipher.encrypt(tenant,recipient);
        String parametersCipher=cipher.encrypt(tenant,parameters);
        db.update("""
            insert into whatsapp_messages(id,tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
                template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,
                status,attempt_count,claimed_at,claim_token,recipient_owner_type)
            values(?,?,null,?,?, 'fee_reminder','en',?,?,?,'PROCESSING',1,now(),?,'PAYLOAD_PATH')
            """,id,tenant,recipientHash,recipientCipher,parametersCipher,digest,
            "generic-final-send-"+UUID.randomUUID(),token);
        return new WhatsAppMessageClaimService.ClaimedMessage(id,tenant,null,recipientHash,recipientCipher,
            "fee_reminder","en",parametersCipher,digest,1,token,null,null,null,null,"PAYLOAD_PATH",null,null);
    }

    private UUID parent(JdbcTemplate db,UUID tenant,String phone) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("""
            insert into parents(tenant_id,first_name,phone)
            values(?,?,?) returning id
            """,UUID.class,tenant,"Guardian "+suffix,phone);
    }

    private void linkPrimaryGuardian(JdbcTemplate db,UUID tenant,UUID student,UUID parent) {
        db.update("""
            insert into student_parents(tenant_id,student_id,parent_id,relation,is_primary)
            values(?,?,?,'PARENT',true)
            """,tenant,student,parent);
    }

    private WhatsAppMessageClaimService.ClaimedMessage messageWithOwner(
            JdbcTemplate db,UUID tenant,String ownerType,UUID student,UUID parent) throws Exception {
        UUID id=UUID.randomUUID(),token=UUID.randomUUID();
        String recipient="+919876543210",parameters="{}";
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(parameters.getBytes(StandardCharsets.UTF_8)));
        String recipientHash=cipher.fingerprint(tenant,recipient),recipientCipher=cipher.encrypt(tenant,recipient);
        String parametersCipher=cipher.encrypt(tenant,parameters);
        db.update("""
            insert into whatsapp_messages(id,tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
                template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,
                status,attempt_count,claimed_at,claim_token,recipient_owner_type,recipient_student_id,recipient_parent_id)
            values(?,?,null,?,?, 'fee_reminder','en',?,?,?,'PROCESSING',1,now(),?,?,?,?)
            """,id,tenant,recipientHash,recipientCipher,parametersCipher,digest,
            "owner-final-send-"+UUID.randomUUID(),token,ownerType,student,parent);
        return new WhatsAppMessageClaimService.ClaimedMessage(id,tenant,null,recipientHash,recipientCipher,
            "fee_reminder","en",parametersCipher,digest,1,token,null,null,null,null,ownerType,student,parent);
    }

    private WhatsAppConsentService consentProxy(Database database) {
        var target=new WhatsAppConsentService(database.jdbc(),cipher);
        PlatformTransactionManager manager=new DataSourceTransactionManager(database.dataSource());
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        return (WhatsAppConsentService)factory.getProxy();
    }

    private FinanceInvoiceReminderFinalSendService proxy(Database database,
            WhatsAppDispatchPreparationService preparation,WhatsAppTenantRateLimitService rate,
            MetaWhatsAppCloudApi provider,int lockTimeoutMillis) {
        var target=new FinanceInvoiceReminderFinalSendService(database.jdbc(),preparation,rate,provider,lockTimeoutMillis);
        PlatformTransactionManager manager=new DataSourceTransactionManager(database.dataSource());
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        return (FinanceInvoiceReminderFinalSendService)factory.getProxy();
    }

    private WhatsAppDispatchPreparationService.PreparedDispatch prepared(UUID tenant) {
        return new WhatsAppDispatchPreparationService.PreparedDispatch(UUID.randomUUID(),tenant,
            "12345678901","v27.0","test-token","+919876543210","fee_reminder","en",
            new com.fasterxml.jackson.databind.ObjectMapper().createArrayNode());
    }

    private void lockAndPay(Connection connection,UUID tenant,UUID invoice) throws Exception {
        try(PreparedStatement lock=connection.prepareStatement(
                "select id from invoices where tenant_id=? and id=? for update")) {
            lock.setObject(1,tenant);lock.setObject(2,invoice);lock.executeQuery().close();
        }
        try(PreparedStatement update=connection.prepareStatement(
                "update invoices set paid_amount=amount,status='PAID' where tenant_id=? and id=?")) {
            update.setObject(1,tenant);update.setObject(2,invoice);assertEquals(1,update.executeUpdate());
        }
    }


    private void configureInboundWebhook(Database database, UUID tenant) {
        database.jdbc().update("""
            update tenant_whatsapp_settings
            set access_token_ciphertext=?,app_secret_ciphertext=?,webhook_verify_token_ciphertext=?
            where tenant_id=?
            """, cipher.encrypt(tenant, "mock-access-token"),
            cipher.encrypt(tenant, WEBHOOK_APP_SECRET),
            cipher.encrypt(tenant, "final-send-webhook-verification"), tenant);
    }

    private byte[] inboundStopPayload(UUID tenant, String providerMessageId) {
        long timestamp = Instant.now().minusSeconds(1).getEpochSecond();
        return ("""
            {"object":"whatsapp_business_account","entry":[{"id":"12345678902","changes":[{"field":"messages",
            "value":{"metadata":{"phone_number_id":"%s"},"messages":[{"from":"919876543210","id":"%s",
            "timestamp":"%d","type":"text","text":{"body":"STOP"}}]}}]}]}
            """).formatted(phoneNumberId(tenant), providerMessageId, timestamp).getBytes(StandardCharsets.UTF_8);
    }

    private String webhookSignature(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }

    private WhatsAppWebhookService.ProcessingSummary processInboundWebhook(
            Database database, UUID tenant, WhatsAppConsentService consent, String providerMessageId) throws Exception {
        byte[] body = inboundStopPayload(tenant, providerMessageId);
        String signature = webhookSignature(body);
        WhatsAppWebhookService webhook = new WhatsAppWebhookService(
            database.jdbc(), cipher, new ObjectMapper(), consent);
        TransactionTemplate transaction = new TransactionTemplate(
            new DataSourceTransactionManager(database.dataSource()));
        return transaction.execute(status -> webhook.process(tenant, signature, body));
    }

    private void cleanup(JdbcTemplate db,UUID tenant) {
        db.update("delete from whatsapp_inbound_events where tenant_id=?",tenant);
        db.update("delete from whatsapp_messages where tenant_id=?",tenant);
        db.update("delete from invoices where tenant_id=?",tenant);
        db.update("delete from assignment_submissions where tenant_id=?",tenant);
        db.update("delete from assignments where tenant_id=?",tenant);
        db.update("delete from enrollments where tenant_id=?",tenant);
        db.update("delete from student_parents where tenant_id=?",tenant);
        db.update("delete from students where tenant_id=?",tenant);
        db.update("delete from parents where tenant_id=?",tenant);
        db.update("delete from batches where tenant_id=?",tenant);
        db.update("delete from classes where tenant_id=?",tenant);
        db.update("delete from academic_years where tenant_id=?",tenant);
        db.update("delete from tenants where id=?",tenant);
    }


    private void awaitDatabaseLockWait(JdbcTemplate db,String queryMarker) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while(System.nanoTime()<deadline) {
            Integer waiting=db.queryForObject("""
                select count(*) from pg_stat_activity
                where datname=current_database() and query like ?
                  and wait_event_type='Lock' and cardinality(pg_blocking_pids(pid))>0
                """,Integer.class,"%"+queryMarker+"%");
            if(waiting!=null&&waiting>0)return;
            Thread.sleep(25);
        }
        fail("Expected the database operation to wait on a final-send PostgreSQL row lock.");
    }

    @Test void changedStudentPhoneSuppressesNonFinanceFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant);
        var claim=messageWithOwner(db,tenant,"STUDENT",student,null);
        db.update("update students set phone='+919876543211' where tenant_id=? and id=?",tenant,student);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("RECIPIENT_NO_LONGER_LINKED",result.reasonCode());
            verify(rate,never()).reserve(any(),any());
            verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally { cleanup(db,tenant); }
    }

    @Test void inactiveStudentSuppressesNonFinanceFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant);
        var claim=messageWithOwner(db,tenant,"STUDENT",student,null);
        db.update("update students set status='INACTIVE' where tenant_id=? and id=?",tenant,student);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("STUDENT_INACTIVE",result.reasonCode());
            verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally { cleanup(db,tenant); }
    }

    @Test void changedPrimaryGuardianSuppressesNonFinanceFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant);
        UUID guardianA=parent(db,tenant,"+919876543210"),guardianB=parent(db,tenant,"+919876543212");
        linkPrimaryGuardian(db,tenant,student,guardianA);
        var claim=messageWithOwner(db,tenant,"PRIMARY_GUARDIAN",student,guardianA);
        db.update("update student_parents set is_primary=false where tenant_id=? and student_id=? and parent_id=?",
            tenant,student,guardianA);
        linkPrimaryGuardian(db,tenant,student,guardianB);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("RECIPIENT_NO_LONGER_LINKED",result.reasonCode());
            verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally { cleanup(db,tenant); }
    }

    @Test void guardianPhoneChangeSuppressesNonFinanceFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),guardian=parent(db,tenant,"+919876543210");
        linkPrimaryGuardian(db,tenant,student,guardian);
        var claim=messageWithOwner(db,tenant,"PRIMARY_GUARDIAN",student,guardian);
        db.update("update parents set phone='+919876543213' where tenant_id=? and id=?",tenant,guardian);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("RECIPIENT_NO_LONGER_LINKED",result.reasonCode());
            verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally { cleanup(db,tenant); }
    }

    @Test void studentPhoneUpdateWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant);
        var claim=messageWithOwner(db,tenant,"STUDENT",student,null);
        WhatsAppConsentService consent=consentProxy(database);
        consent.optIn(tenant,"+919876543210","WEB_FORM","student-owner-form");
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-student-owner");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Integer> update=executor.submit(()->db.update(
                "update students set phone='+919876543214' where tenant_id=? and id=?",tenant,student));
            awaitDatabaseLockWait(db, "update students set phone");
            assertFalse(update.isDone(),"Student phone change must wait while the final provider request holds the owner lock.");
            releaseProvider.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,update.get(5,TimeUnit.SECONDS));
        } finally { releaseProvider.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }

    @Test void crossTenantStudentParentRelationshipIsRejected() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenantA=tenant(db),tenantB=tenant(db);
        UUID student=student(db,tenantA),guardian=parent(db,tenantB,"+919876543215");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->db.update("""
                insert into student_parents(tenant_id,student_id,parent_id,relation,is_primary)
                values(?,?,?,'PARENT',true)
                """,tenantA,student,guardian));
        } finally { cleanup(db,tenantA);cleanup(db,tenantB); }
    }

    @Test void paymentLockAcquiredFirstCausesFinalPreflightToSuppressReminder() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),invoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenAnswer(invocation->{
            String status=db.queryForObject("select status from invoices where tenant_id=? and id=?",
                String.class,tenant,invoice);
            return "PAID".equals(status)
                ? WhatsAppDispatchPreparationService.PreparationResult.denied("INVOICE_NOT_REMINDER_ELIGIBLE")
                : new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY");
        });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try(Connection payment=database.dataSource().getConnection()) {
            payment.setAutoCommit(false);
            lockAndPay(payment,tenant,invoice);
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.send(claim));
            awaitDatabaseLockWait(db, "select student_id from invoices");
            assertFalse(send.isDone(),"Dispatch must wait for the payment transaction's invoice lock.");
            payment.commit();
            var result=send.get(5,TimeUnit.SECONDS);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("INVOICE_NOT_REMINDER_ELIGIBLE",result.reasonCode());
            verify(rate,never()).reserve(any(),any());
            verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally {
            executor.shutdownNow();
            cleanup(db,tenant);
        }
    }

    @Test void dispatchLockAcquiredFirstMakesPaymentWaitUntilBoundedProviderRequestReturns() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),invoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-final-send");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.send(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS),"Final provider call should begin after the invoice lock.");
            Future<Integer> payment=executor.submit(()->db.update(
                "update invoices set paid_amount=amount,status='PAID' where tenant_id=? and id=?",tenant,invoice));
            awaitDatabaseLockWait(db, "update invoices set paid_amount");
            assertFalse(payment.isDone(),"Payment update must wait while the final provider request holds the invoice lock.");
            releaseProvider.countDown();
            var result=send.get(5,TimeUnit.SECONDS);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,result.outcome());
            assertTrue(result.providerResult().successful());
            assertEquals(1,payment.get(5,TimeUnit.SECONDS));
            assertEquals("PAID",db.queryForObject("select status from invoices where tenant_id=? and id=?",
                String.class,tenant,invoice));
            verify(provider,times(1)).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally {
            releaseProvider.countDown();
            executor.shutdownNow();
            cleanup(db,tenant);
        }
    }

    @Test void staleClaimTokenSuppressesProviderRequestAfterInvoiceLock() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),invoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        db.update("update whatsapp_messages set claim_token=? where id=? and tenant_id=?",
            UUID.randomUUID(),claim.id(),tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.send(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.CLAIM_LOST,result.outcome());
            verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void invoiceLockTimeoutFailsClosedBeforePreparationOrProviderCall() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),invoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,100);
        try(Connection payment=database.dataSource().getConnection()) {
            payment.setAutoCommit(false);
            try(PreparedStatement lock=payment.prepareStatement(
                    "select id from invoices where tenant_id=? and id=? for update")) {
                lock.setObject(1,tenant);lock.setObject(2,invoice);lock.executeQuery().close();
            }
            assertThrows(FinanceInvoiceReminderFinalSendService.InvoiceLockTimeoutException.class,
                ()->service.send(claim));
            verifyNoInteractions(preparation,rate,provider);
            payment.rollback();
        } finally { cleanup(db,tenant); }
    }

    @Test void changedInvoiceLinkageSuppressesSendAfterInvoiceLock() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant);
        UUID invoice=invoice(db,tenant,student),otherInvoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        db.update("update whatsapp_messages set invoice_id=? where id=? and tenant_id=?",
            otherInvoice,claim.id(),tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.send(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.CLAIM_LOST,result.outcome());
            verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void consentOptOutWaitsForFinalProviderRequestToReleaseSharedRecipientLock() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),invoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        String recipient="+919876543210";
        WhatsAppConsentService consent=consentProxy(database);
        consent.optIn(tenant,recipient,"WEB_FORM","form-1234");
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-consent-lock");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.send(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Map<String,Object>> optOut=executor.submit(
                ()->consent.optOut(tenant,recipient,"USER_REQUEST",null));
            awaitDatabaseLockWait(db, "pg_advisory_xact_lock");
            assertFalse(optOut.isDone(),"Consent revocation must wait while the final provider request holds the shared recipient lock.");
            releaseProvider.countDown();
            var sent=send.get(5,TimeUnit.SECONDS);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,sent.outcome());
            assertTrue(sent.providerResult().successful());
            assertEquals("REVOKED",optOut.get(5,TimeUnit.SECONDS).get("status"));
            assertEquals("REVOKED",consent.status(tenant,recipient).get("status"));
            verify(provider,times(1)).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally {
            releaseProvider.countDown();
            executor.shutdownNow();
            cleanup(db,tenant);
        }
    }

    @Test void committedConsentOptOutSuppressesFinalProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant),invoice=invoice(db,tenant,student);
        var claim=message(db,tenant,invoice);
        String recipient="+919876543210";
        WhatsAppConsentService consent=consentProxy(database);
        consent.optIn(tenant,recipient,"WEB_FORM","form-1234");
        consent.optOut(tenant,recipient,"USER_REQUEST",null);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        when(preparation.prepare(claim)).thenAnswer(invocation->{
            String status=db.queryForObject("""
                select consent_status from whatsapp_consents where tenant_id=? and recipient_hash=?
                """,String.class,tenant,cipher.fingerprint(tenant,recipient));
            return "REVOKED".equals(status)
                ? WhatsAppDispatchPreparationService.PreparationResult.denied("CONSENT_REVOKED")
                : new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY");
        });
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.send(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("CONSENT_REVOKED",result.reasonCode());
            verify(rate,never()).reserve(any(),any());
            verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally { cleanup(db,tenant); }
    }
    
    @Test void nonFinanceOptOutWaitsForSharedFinalProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        String recipient="+919876543210";
        WhatsAppConsentService consent=consentProxy(database);
        consent.optIn(tenant,recipient,"WEB_FORM","non-finance-form");
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-non-finance-consent");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Map<String,Object>> optOut=executor.submit(
                ()->consent.optOut(tenant,recipient,"USER_REQUEST",null));
            awaitDatabaseLockWait(db, "pg_advisory_xact_lock");
            assertFalse(optOut.isDone(),"Non-finance opt-out must wait for the shared final-send recipient lock.");
            releaseProvider.countDown();
            var sent=send.get(5,TimeUnit.SECONDS);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,sent.outcome());
            assertTrue(sent.providerResult().successful());
            assertEquals("REVOKED",optOut.get(5,TimeUnit.SECONDS).get("status"));
            verify(provider,times(1)).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        } finally {
            releaseProvider.countDown();executor.shutdownNow();cleanup(db,tenant);
        }
    }

    @Test void inactiveTenantSuppressesNonFinanceFinalSendBeforePreparation() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        db.update("update tenants set status='SUSPENDED' where id=?",tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("TENANT_INACTIVE",result.reasonCode());
            verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void disabledSettingsSuppressNonFinanceFinalSendBeforePreparation() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        db.update("update tenant_whatsapp_settings set enabled=false where tenant_id=?",tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("SETTINGS_DISABLED",result.reasonCode());
            verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void pausedTemplateSuppressesNonFinanceFinalSendBeforePreparation() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        db.update("update whatsapp_templates set provider_status='PAUSED' where tenant_id=? and template_name='fee_reminder'",tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("TEMPLATE_NOT_APPROVED",result.reasonCode());
            verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void settingsDisableWaitsForInFlightNonFinanceProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-settings-lock");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Integer> disable=executor.submit(()->db.update(
                "update tenant_whatsapp_settings set enabled=false where tenant_id=?",tenant));
            awaitDatabaseLockWait(db, "update tenant_whatsapp_settings set enabled");
            assertFalse(disable.isDone(),"Settings disable must wait for the bounded final provider request.");
            releaseProvider.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,
                send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,disable.get(5,TimeUnit.SECONDS));
            assertFalse(Boolean.TRUE.equals(db.queryForObject(
                "select enabled from tenant_whatsapp_settings where tenant_id=?",Boolean.class,tenant)));
        } finally { releaseProvider.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }

    @Test void templatePauseWaitsForInFlightNonFinanceProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-template-lock");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Integer> pause=executor.submit(()->db.update(
                "update whatsapp_templates set provider_status='PAUSED' where tenant_id=? and template_name='fee_reminder'",
                tenant));
            awaitDatabaseLockWait(db, "update whatsapp_templates set provider_status");
            assertFalse(pause.isDone(),"Template pause must wait for the bounded final provider request.");
            releaseProvider.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,
                send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,pause.get(5,TimeUnit.SECONDS));
            assertEquals("PAUSED",db.queryForObject(
                "select provider_status from whatsapp_templates where tenant_id=? and template_name='fee_reminder'",
                String.class,tenant));
        } finally { releaseProvider.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }

    
    @Test void tenantSuspensionWaitsForInFlightNonFinanceProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db);var claim=messageWithoutInvoice(db,tenant);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-tenant-lock");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Integer> suspend=executor.submit(()->db.update(
                "update tenants set status='SUSPENDED' where id=?",tenant));
            awaitDatabaseLockWait(db, "update tenants set status");
            assertFalse(suspend.isDone(),"Tenant suspension must wait for the bounded final provider request.");
            releaseProvider.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,
                send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,suspend.get(5,TimeUnit.SECONDS));
            assertEquals("SUSPENDED",db.queryForObject(
                "select status from tenants where id=?",String.class,tenant));
        } finally { releaseProvider.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }


    @Test void guardianLinkChangeWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenant=tenant(db),student=student(db,tenant);
        UUID guardianA=parent(db,tenant,"+919876543210"),guardianB=parent(db,tenant,"+919876543212");
        linkPrimaryGuardian(db,tenant,student,guardianA);
        var claim=messageWithOwner(db,tenant,"PRIMARY_GUARDIAN",student,guardianA);
        WhatsAppConsentService consent=consentProxy(database);
        consent.optIn(tenant,"+919876543210","WEB_FORM","guardian-owner-form");
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch providerEntered=new CountDownLatch(1),releaseProvider=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(invocation->{
                providerEntered.countDown();
                if(!releaseProvider.await(5,TimeUnit.SECONDS))throw new TimeoutException("Provider test release timed out.");
                return MetaWhatsAppCloudApi.SendResult.success("wamid-guardian-link-lock");
            });
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        CountDownLatch relationshipUpdateStarted=new CountDownLatch(1);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(providerEntered.await(5,TimeUnit.SECONDS));
            Future<Integer> relationshipUpdate=executor.submit(()->{
                relationshipUpdateStarted.countDown();
                return db.update("""
                    /* guardian-link-replacement-test */
                    update student_parents set parent_id=?
                    where tenant_id=? and student_id=? and parent_id=? and is_primary=true
                    """,guardianB,tenant,student,guardianA);
            });
            assertTrue(relationshipUpdateStarted.await(5,TimeUnit.SECONDS));
            awaitDatabaseLockWait(db,"guardian-link-replacement-test");
            assertFalse(relationshipUpdate.isDone(),
                "Primary guardian replacement must wait while final dispatch holds the relationship row lock.");
            releaseProvider.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,
                send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,relationshipUpdate.get(5,TimeUnit.SECONDS));
            assertEquals(guardianB,db.queryForObject("""
                select parent_id from student_parents
                where tenant_id=? and student_id=? and is_primary=true
                """,UUID.class,tenant,student));
        } finally { releaseProvider.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }

    @Test void whatsappMessageOwnerForeignKeysRejectCrossTenantReferences() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();
        UUID tenantA=tenant(db),tenantB=tenant(db);
        UUID studentA=student(db,tenantA),studentB=student(db,tenantB),guardianB=parent(db,tenantB,"+919876543216");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                ()->messageWithOwner(db,tenantA,"STUDENT",studentB,null),
                "A message tenant must not reference a student owned by another tenant.");
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                ()->messageWithOwner(db,tenantA,"PRIMARY_GUARDIAN",studentA,guardianB),
                "A message tenant must not reference a guardian owned by another tenant.");
        } finally { cleanup(db,tenantA);cleanup(db,tenantB); }
    }
    @Test void deletedHomeworkAssignmentSuppressesFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        db.update("delete from assignments where tenant_id=? and id=?",tenant,homework.assignment());
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ASSIGNMENT_STALE",result.reasonCode());verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void changedHomeworkDueDateSuppressesFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        db.update("update assignments set due_at=? where tenant_id=? and id=?",homework.dueAt().plusDays(1),tenant,homework.assignment());
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ASSIGNMENT_STALE",result.reasonCode());verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void movedHomeworkBatchSuppressesFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        db.update("update assignments set batch_id=? where tenant_id=? and id=?",homework.alternateBatch(),tenant,homework.assignment());
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ASSIGNMENT_STALE",result.reasonCode());verifyNoInteractions(preparation,rate,provider);
            assertNull(db.queryForObject("select assignment_id from whatsapp_messages where id=?",UUID.class,claim.id()));
        } finally { cleanup(db,tenant); }
    }

    @Test void inactiveHomeworkEnrollmentSuppressesFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        db.update("update enrollments set status='INACTIVE' where tenant_id=? and student_id=? and batch_id=?",
            tenant,homework.student(),homework.batch());
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var provider=mock(MetaWhatsAppCloudApi.class);var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ENROLLMENT_INACTIVE",result.reasonCode());verifyNoInteractions(rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void homeworkAssignmentDeleteWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(inv->{entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new TimeoutException();return MetaWhatsAppCloudApi.SendResult.success("wamid-homework-delete");});
        var service=proxy(database,preparation,rate,provider,2000);ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            Future<Integer> deletion=executor.submit(()->db.update("""
                /* homework-assignment-delete-test */
                delete from assignments where tenant_id=? and id=?
                """,tenant,homework.assignment()));
            awaitDatabaseLockWait(db,"homework-assignment-delete-test");assertFalse(deletion.isDone());release.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,deletion.get(5,TimeUnit.SECONDS));
            assertNull(db.queryForObject("select assignment_id from whatsapp_messages where id=?",UUID.class,claim.id()));
        } finally {release.countDown();executor.shutdownNow();cleanup(db,tenant);}
    }

    @Test void homeworkDueDateChangeWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        java.time.LocalDateTime changed=homework.dueAt().plusDays(1);
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(inv->{entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new TimeoutException();return MetaWhatsAppCloudApi.SendResult.success("wamid-homework-due");});
        var service=proxy(database,preparation,rate,provider,2000);ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            Future<Integer> update=executor.submit(()->db.update("""
                /* homework-assignment-due-update-test */
                update assignments set due_at=? where tenant_id=? and id=?
                """,changed,tenant,homework.assignment()));
            awaitDatabaseLockWait(db,"homework-assignment-due-update-test");assertFalse(update.isDone());release.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,update.get(5,TimeUnit.SECONDS));
            assertEquals(changed,db.queryForObject("select due_at from assignments where tenant_id=? and id=?",
                java.time.LocalDateTime.class,tenant,homework.assignment()));
        } finally {release.countDown();executor.shutdownNow();cleanup(db,tenant);}
    }

    @Test void homeworkBatchMoveWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(inv->{entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new TimeoutException();return MetaWhatsAppCloudApi.SendResult.success("wamid-homework-batch");});
        var service=proxy(database,preparation,rate,provider,2000);ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            Future<Integer> move=executor.submit(()->db.update("""
                /* homework-assignment-batch-move-test */
                update assignments set batch_id=? where tenant_id=? and id=?
                """,homework.alternateBatch(),tenant,homework.assignment()));
            awaitDatabaseLockWait(db,"homework-assignment-batch-move-test");assertFalse(move.isDone());release.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,move.get(5,TimeUnit.SECONDS));
            assertNull(db.queryForObject("select assignment_id from whatsapp_messages where id=?",UUID.class,claim.id()));
            assertNull(db.queryForObject("select assignment_batch_id from whatsapp_messages where id=?",UUID.class,claim.id()));
        } finally {release.countDown();executor.shutdownNow();cleanup(db,tenant);}
    }

    @Test void movedHomeworkEnrollmentSuppressesFinalSend() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        db.update("update enrollments set batch_id=? where tenant_id=? and student_id=? and batch_id=?",
            homework.alternateBatch(),tenant,homework.student(),homework.batch());
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var provider=mock(MetaWhatsAppCloudApi.class);var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ENROLLMENT_INACTIVE",result.reasonCode());verifyNoInteractions(rate,provider);
        } finally {cleanup(db,tenant);}
    }

    @Test void homeworkEnrollmentDeactivationWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(inv->{entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new TimeoutException();return MetaWhatsAppCloudApi.SendResult.success("wamid-enrollment-deactivate");});
        var service=proxy(database,preparation,rate,provider,2000);ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            Future<Integer> update=executor.submit(()->db.update("""
                /* homework-enrollment-deactivate-test */
                update enrollments set status='INACTIVE'
                where tenant_id=? and student_id=? and batch_id=?
                """,tenant,homework.student(),homework.batch()));
            awaitDatabaseLockWait(db,"homework-enrollment-deactivate-test");assertFalse(update.isDone());release.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,update.get(5,TimeUnit.SECONDS));
        } finally {release.countDown();executor.shutdownNow();cleanup(db,tenant);}
    }

    @Test void homeworkEnrollmentReassignmentWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        var preparation=mock(WhatsAppDispatchPreparationService.class);var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(inv->{entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new TimeoutException();return MetaWhatsAppCloudApi.SendResult.success("wamid-enrollment-move");});
        var service=proxy(database,preparation,rate,provider,2000);ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            Future<Integer> update=executor.submit(()->db.update("""
                /* homework-enrollment-reassign-test */
                update enrollments set batch_id=?
                where tenant_id=? and student_id=? and batch_id=?
                """,homework.alternateBatch(),tenant,homework.student(),homework.batch()));
            awaitDatabaseLockWait(db,"homework-enrollment-reassign-test");assertFalse(update.isDone());release.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,update.get(5,TimeUnit.SECONDS));
        } finally {release.countDown();executor.shutdownNow();cleanup(db,tenant);}
    }


    @Test void submittedHomeworkSuppressesFinalSendBeforeRateReservation() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        db.update("""
            insert into assignment_submissions(id,tenant_id,assignment_id,student_id,submitted_at,status)
            values(?,?,?,?,CURRENT_TIMESTAMP,'SUBMITTED')
            """,UUID.randomUUID(),tenant,homework.assignment(),homework.student());
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ALREADY_SUBMITTED",result.reasonCode());
            verify(preparation).prepare(claim);
            verifyNoInteractions(rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void pastDueHomeworkSuppressesFinalSendBeforePreparation() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture original=homeworkFixture(db,tenant);
        java.time.LocalDateTime past=java.time.LocalDateTime.now().minusHours(1).withNano(0);
        db.update("update assignments set due_at=? where tenant_id=? and id=?",past,tenant,original.assignment());
        HomeworkFixture homework=new HomeworkFixture(original.student(),original.batch(),original.alternateBatch(),original.assignment(),past);
        var claim=messageWithHomework(db,tenant,homework);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        var service=proxy(database,preparation,rate,provider,2000);
        try {
            var result=service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED,result.outcome());
            assertEquals("HOMEWORK_ASSIGNMENT_PAST_DUE",result.reasonCode());
            verifyNoInteractions(preparation,rate,provider);
        } finally { cleanup(db,tenant); }
    }

    @Test void homeworkSubmissionInsertWaitsForInFlightProviderRequest() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db);
        HomeworkFixture homework=homeworkFixture(db,tenant);var claim=messageWithHomework(db,tenant,homework);
        var preparation=mock(WhatsAppDispatchPreparationService.class);
        var rate=mock(WhatsAppTenantRateLimitService.class);
        var provider=mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant),"READY"));
        when(rate.reserve(tenant,claim.claimToken())).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenAnswer(inv->{entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new TimeoutException();return MetaWhatsAppCloudApi.SendResult.success("wamid-homework-submission");});
        var service=proxy(database,preparation,rate,provider,2000);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send=executor.submit(()->service.sendAny(claim));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            Future<Integer> submission=executor.submit(()->db.update("""
                /* homework-submission-insert-test */
                with locked_assignment as (
                    select due_at from assignments where tenant_id=? and id=? for update
                )
                insert into assignment_submissions(id,tenant_id,assignment_id,student_id,submitted_at,status)
                select ?,?,?,?,CURRENT_TIMESTAMP,
                    case when due_at is not null and due_at<CURRENT_TIMESTAMP then 'LATE' else 'SUBMITTED' end
                from locked_assignment
                on conflict(assignment_id,student_id) do update
                    set submitted_at=excluded.submitted_at,status=excluded.status
                    where assignment_submissions.tenant_id=excluded.tenant_id
                      and assignment_submissions.status='PENDING'
                """,tenant,homework.assignment(),UUID.randomUUID(),tenant,homework.assignment(),homework.student()));
            awaitDatabaseLockWait(db,"homework-submission-insert-test");
            assertFalse(submission.isDone(),"Homework submission must wait while the bounded provider request holds the assignment lock.");
            release.countDown();
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT,send.get(5,TimeUnit.SECONDS).outcome());
            assertEquals(1,submission.get(5,TimeUnit.SECONDS));
            assertEquals("SUBMITTED",db.queryForObject("""
                select status from assignment_submissions where tenant_id=? and assignment_id=? and student_id=?
                """,String.class,tenant,homework.assignment(),homework.student()));
        } finally { release.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }


    @Test void inboundStopWebhookRevokesConsentAndSuppressesSubsequentFinalSend() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        UUID tenant = tenant(db);
        var claim = messageWithoutInvoice(db, tenant);
        String recipient = "+919876543210";
        WhatsAppConsentService consent = consentProxy(database);
        try {
            configureInboundWebhook(database, tenant);
            consent.optIn(tenant, recipient, "WEB_FORM", "inbound-stop-form");
            var summary = processInboundWebhook(database, tenant, consent,
                "wamid.inbound.final-send." + UUID.randomUUID());
            assertEquals(1, summary.inboundOptOuts());
            assertEquals("REVOKED", consent.status(tenant, recipient).get("status"));

            ObjectMapper mapper = new ObjectMapper();
            var policy = new WhatsAppDispatchPolicyService(db, cipher, mapper);
            var preparation = new WhatsAppDispatchPreparationService(db, cipher, policy, mapper);
            var rate = mock(WhatsAppTenantRateLimitService.class);
            var provider = mock(MetaWhatsAppCloudApi.class);
            var service = proxy(database, preparation, rate, provider, 2000);

            var result = service.sendAny(claim);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.DENIED, result.outcome());
            assertEquals("CONSENT_REVOKED", result.reasonCode());
            verifyNoInteractions(rate, provider);
        } finally {
            cleanup(db, tenant);
        }
    }

    @Test void inboundStopWebhookWaitsForInFlightNonFinanceProviderRequest() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        UUID tenant = tenant(db);
        var claim = messageWithoutInvoice(db, tenant);
        String recipient = "+919876543210";
        WhatsAppConsentService consent = consentProxy(database);
        configureInboundWebhook(database, tenant);
        consent.optIn(tenant, recipient, "WEB_FORM", "inbound-race-form");

        var preparation = mock(WhatsAppDispatchPreparationService.class);
        var rate = mock(WhatsAppTenantRateLimitService.class);
        var provider = mock(MetaWhatsAppCloudApi.class);
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared(tenant), "READY"));
        when(rate.reserve(tenant, claim.claimToken())).thenReturn(
            new WhatsAppTenantRateLimitService.Reservation(
                WhatsAppTenantRateLimitService.Outcome.RESERVED, Instant.now(), null, 1));

        CountDownLatch providerEntered = new CountDownLatch(1);
        CountDownLatch releaseProvider = new CountDownLatch(1);
        when(provider.sendTemplate(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
            .thenAnswer(invocation -> {
                providerEntered.countDown();
                if (!releaseProvider.await(5, TimeUnit.SECONDS)) {
                    throw new TimeoutException("Provider test release timed out.");
                }
                return MetaWhatsAppCloudApi.SendResult.success("wamid-inbound-stop-race");
            });

        var service = proxy(database, preparation, rate, provider, 2000);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<FinanceInvoiceReminderFinalSendService.Result> send =
                executor.submit(() -> service.sendAny(claim));
            assertTrue(providerEntered.await(5, TimeUnit.SECONDS));

            Future<WhatsAppWebhookService.ProcessingSummary> inbound = executor.submit(
                () -> processInboundWebhook(database, tenant, consent,
                    "wamid.inbound.race." + UUID.randomUUID()));
            awaitDatabaseLockWait(db, "pg_advisory_xact_lock");
            assertFalse(inbound.isDone(),
                "Inbound STOP must wait while final dispatch holds the shared recipient-consent lock.");

            releaseProvider.countDown();
            var sent = send.get(5, TimeUnit.SECONDS);
            assertEquals(FinanceInvoiceReminderFinalSendService.Outcome.PROVIDER_RESULT, sent.outcome());
            assertTrue(sent.providerResult().successful());

            var processed = inbound.get(5, TimeUnit.SECONDS);
            assertEquals(1, processed.inboundOptOuts());
            assertEquals("REVOKED", consent.status(tenant, recipient).get("status"));
            verify(provider, times(1)).sendTemplate(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), any());
        } finally {
            releaseProvider.countDown();
            executor.shutdownNow();
            cleanup(db, tenant);
        }
    }


}
