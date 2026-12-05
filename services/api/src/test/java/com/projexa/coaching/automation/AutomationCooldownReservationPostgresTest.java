package com.projexa.coaching.automation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.service.AutomationEngine;
import com.projexa.coaching.automation.service.AutomationExecutionService;
import com.projexa.coaching.whatsapp.WhatsAppMessageQueueService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AutomationCooldownReservationPostgresTest {
    private record Database(DataSource dataSource, JdbcTemplate jdbc) {}

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Automation cooldown concurrency tests require PostgreSQL in CI.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource ds=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(ds,new JdbcTemplate(ds));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("insert into tenants(name,slug,status,timezone,contact_email) values(?,?,'ACTIVE','Asia/Kolkata',?) returning id",
                UUID.class,"Cooldown concurrency "+suffix,"cooldown-"+suffix,"cooldown-"+suffix+"@example.test");
    }

    private UUID rule(JdbcTemplate db,UUID tenant,int cooldown) {
        UUID id=db.queryForObject("insert into automation_rules(tenant_id,name,trigger_event,active,cooldown_seconds,max_depth) values(?,?,?,true,?,5) returning id",
                UUID.class,tenant,"Cooldown concurrency rule","audit.cooldown.test",cooldown);
        db.update("insert into automation_actions(rule_id,action_type,action_config,action_order) values(?,?,?::jsonb,0)",
                id,"SEND_WHATSAPP_TEMPLATE","{\"recipientMode\":\"PAYLOAD_PATH\",\"recipientPath\":\"phone\",\"templateName\":\"cooldown_test\",\"language\":\"en\",\"parameters\":{}}");
        return id;
    }

    private AutomationExecutionService service(Database database,WhatsAppMessageQueueService queue) {
        return new AutomationExecutionService(database.jdbc(),new ObjectMapper(),new AutomationEngine(),
                new DataSourceTransactionManager(database.dataSource()),queue);
    }

    private Map<String,Object> payload() { return Map.of("phone","+919876543210","_automationDepth",0); }


    private Map<String,Object> payload(String cooldownKey) {
        Map<String,Object> scoped=new HashMap<>(payload());
        scoped.put("_automationCooldownKey",cooldownKey);
        return scoped;
    }

    private Connection holdRuleAdvisoryLock(Database database,UUID tenant,UUID rule) throws Exception {
        Connection connection=database.dataSource().getConnection();
        connection.setAutoCommit(false);
        int tenantHash=database.jdbc().queryForObject("select hashtext(?::text)",Integer.class,tenant.toString());
        int ruleHash=database.jdbc().queryForObject("select hashtext(?::text)",Integer.class,rule.toString());
        try(PreparedStatement statement=connection.prepareStatement("select pg_advisory_xact_lock(?,?)")) {
            statement.setInt(1,tenantHash);statement.setInt(2,ruleHash);statement.execute();
        }
        return connection;
    }

    private void awaitWaiters(JdbcTemplate db,UUID tenant,UUID rule,int expected) throws Exception {
        long classId=Integer.toUnsignedLong(db.queryForObject("select hashtext(?::text)",Integer.class,tenant.toString()));
        long objectId=Integer.toUnsignedLong(db.queryForObject("select hashtext(?::text)",Integer.class,rule.toString()));
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<deadline) {
            Integer count=db.queryForObject("select count(*) from pg_locks where locktype='advisory' and not granted and objsubid=2 and classid::bigint=? and objid::bigint=?",
                    Integer.class,classId,objectId);
            if(count!=null&&count==expected)return;
            Thread.sleep(25);
        }
        fail("Expected "+expected+" concurrent advisory-lock waiters for the rule.");
    }

    private void cleanup(JdbcTemplate db,UUID tenant,UUID rule) {
        db.update("delete from automation_run_actions where run_id in (select id from automation_runs where tenant_id=? and rule_id=?)",tenant,rule);
        db.update("delete from automation_runs where tenant_id=? and rule_id=?",tenant,rule);
        db.update("delete from automation_actions where rule_id=?",rule);
        db.update("delete from automation_conditions where rule_id=?",rule);
        db.update("delete from automation_rules where id=?",rule);
        db.update("delete from tenants where id=?",tenant);
    }

    private void blockQueue(WhatsAppMessageQueueService queue,AtomicInteger calls,CountDownLatch entered,CountDownLatch release) {
        doAnswer(invocation->{
            calls.incrementAndGet();entered.countDown();
            if(!release.await(8,TimeUnit.SECONDS))throw new TimeoutException("Queue test release timed out.");
            return new WhatsAppMessageQueueService.QueueResult(UUID.randomUUID(),"PENDING_POLICY",false);
        }).when(queue).enqueue(any(UUID.class),any(WhatsAppMessageQueueService.EnqueueRequest.class));
    }

    @Test void concurrentEventsSerializeCooldownCheckAndRunReservation() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),rule=rule(db,tenant,300);
        WhatsAppMessageQueueService queue=mock(WhatsAppMessageQueueService.class);
        AtomicInteger calls=new AtomicInteger();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        blockQueue(queue,calls,entered,release);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Connection externalLock=null;
        try {
            externalLock=holdRuleAdvisoryLock(database,tenant,rule);
            CountDownLatch ready=new CountDownLatch(2);
            AutomationExecutionService service=service(database,queue);
            Future<?> first=executor.submit(()->{ready.countDown();service.executeEvent(tenant,"audit.cooldown.test","event-a",payload());});
            Future<?> second=executor.submit(()->{ready.countDown();service.executeEvent(tenant,"audit.cooldown.test","event-b",payload());});
            assertTrue(ready.await(5,TimeUnit.SECONDS));
            awaitWaiters(db,tenant,rule,2);
            externalLock.commit();
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(!first.isDone()&&!second.isDone()&&System.nanoTime()<deadline)Thread.sleep(25);
            assertTrue(first.isDone()||second.isDone(),"The cooldown-suppressed event should finish while the first action is held.");
            assertEquals(1,calls.get(),"Only one distinct event should pass the non-zero cooldown reservation.");
            release.countDown();
            first.get(8,TimeUnit.SECONDS);second.get(8,TimeUnit.SECONDS);
            assertEquals(1,db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=?",Integer.class,tenant,rule));
            service.executeEvent(tenant,"audit.cooldown.test","event-after-success",payload());
            assertEquals(1,calls.get(),"A recent successful run must still suppress another event.");
        } finally {
            release.countDown();
            if(externalLock!=null){try{externalLock.rollback();}catch(Exception ignored){}try{externalLock.close();}catch(Exception ignored){}}
            executor.shutdownNow();
            cleanup(db,tenant,rule);
        }
    }

    @Test void zeroCooldownStillAllowsConcurrentDistinctEvents() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),rule=rule(db,tenant,0);
        WhatsAppMessageQueueService queue=mock(WhatsAppMessageQueueService.class);
        AtomicInteger calls=new AtomicInteger();CountDownLatch entered=new CountDownLatch(2),release=new CountDownLatch(1);
        blockQueue(queue,calls,entered,release);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Connection externalLock=null;
        try {
            externalLock=holdRuleAdvisoryLock(database,tenant,rule);
            CountDownLatch ready=new CountDownLatch(2);AutomationExecutionService service=service(database,queue);
            Future<?> first=executor.submit(()->{ready.countDown();service.executeEvent(tenant,"audit.cooldown.test","zero-a",payload());});
            Future<?> second=executor.submit(()->{ready.countDown();service.executeEvent(tenant,"audit.cooldown.test","zero-b",payload());});
            assertTrue(ready.await(5,TimeUnit.SECONDS));awaitWaiters(db,tenant,rule,2);
            externalLock.commit();
            assertTrue(entered.await(8,TimeUnit.SECONDS),"Both events should pass when cooldown is zero.");
            release.countDown();first.get(8,TimeUnit.SECONDS);second.get(8,TimeUnit.SECONDS);
            assertEquals(2,calls.get());
            assertEquals(2,db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=?",Integer.class,tenant,rule));
        } finally {
            release.countDown();
            if(externalLock!=null){try{externalLock.rollback();}catch(Exception ignored){}try{externalLock.close();}catch(Exception ignored){}}
            executor.shutdownNow();cleanup(db,tenant,rule);
        }
    }


    @Test
    void concurrentEventsForDifferentStudentsHaveIndependentCooldownScopes() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),rule=rule(db,tenant,300);
        WhatsAppMessageQueueService queue=mock(WhatsAppMessageQueueService.class);
        AtomicInteger calls=new AtomicInteger();CountDownLatch entered=new CountDownLatch(2),release=new CountDownLatch(1);
        blockQueue(queue,calls,entered,release);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        UUID studentOne=UUID.randomUUID(),studentTwo=UUID.randomUUID();
        try {
            AutomationExecutionService service=service(database,queue);
            Future<?> first=executor.submit(()->service.executeEvent(tenant,"audit.cooldown.test","student-one-event",payload(studentOne.toString())));
            Future<?> second=executor.submit(()->service.executeEvent(tenant,"audit.cooldown.test","student-two-event",payload(studentTwo.toString())));
            assertTrue(entered.await(8,TimeUnit.SECONDS),"Both student-scoped events should pass the same rule cooldown.");
            assertEquals(2,calls.get());
            release.countDown();first.get(8,TimeUnit.SECONDS);second.get(8,TimeUnit.SECONDS);
            assertEquals(2,db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=? and status='SUCCESS'",Integer.class,tenant,rule));
            service.executeEvent(tenant,"audit.cooldown.test","student-one-repeat",payload(studentOne.toString()));
            service.executeEvent(tenant,"audit.cooldown.test","student-two-repeat",payload(studentTwo.toString()));
            assertEquals(2,calls.get(),"A successful run suppresses repeats only for the same student scope.");
        } finally {
            release.countDown();executor.shutdownNow();executor.awaitTermination(5,TimeUnit.SECONDS);cleanup(db,tenant,rule);
        }
    }

    @Test
    void inFlightReservationSuppressesAnotherEventForTheSameStudentScope() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),rule=rule(db,tenant,300);
        WhatsAppMessageQueueService queue=mock(WhatsAppMessageQueueService.class);
        AtomicInteger calls=new AtomicInteger();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        blockQueue(queue,calls,entered,release);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        UUID student=UUID.randomUUID();
        try {
            AutomationExecutionService service=service(database,queue);
            Future<?> first=executor.submit(()->service.executeEvent(tenant,"audit.cooldown.test","student-event-a",payload(student.toString())));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            service.executeEvent(tenant,"audit.cooldown.test","student-event-b",payload(student.toString()));
            assertEquals(1,calls.get(),"The RUNNING reservation should suppress another event for the same student.");
            assertEquals(1,db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=?",Integer.class,tenant,rule));
            release.countDown();first.get(8,TimeUnit.SECONDS);
        } finally {
            release.countDown();executor.shutdownNow();executor.awaitTermination(5,TimeUnit.SECONDS);cleanup(db,tenant,rule);
        }
    }

    @Test void failedRunDoesNotStartCooldownAndAllowsAnotherEvent() {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),rule=rule(db,tenant,300);
        WhatsAppMessageQueueService queue=mock(WhatsAppMessageQueueService.class);AtomicInteger calls=new AtomicInteger();
        doAnswer(invocation->{
            if(calls.incrementAndGet()==1)throw new IllegalArgumentException("Simulated permanent queue failure");
            return new WhatsAppMessageQueueService.QueueResult(UUID.randomUUID(),"PENDING_POLICY",false);
        }).when(queue).enqueue(any(UUID.class),any(WhatsAppMessageQueueService.EnqueueRequest.class));
        try {
            AutomationExecutionService service=service(database,queue);
            service.executeEvent(tenant,"audit.cooldown.test","failed-event",payload());
            assertEquals("FAILED",db.queryForObject("select status from automation_runs where tenant_id=? and rule_id=? and event_id='failed-event'",String.class,tenant,rule));
            service.executeEvent(tenant,"audit.cooldown.test","next-event",payload());
            assertEquals(2,calls.get());
            assertEquals(2,db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=?",Integer.class,tenant,rule));
        } finally { cleanup(db,tenant,rule); }
    }
}
