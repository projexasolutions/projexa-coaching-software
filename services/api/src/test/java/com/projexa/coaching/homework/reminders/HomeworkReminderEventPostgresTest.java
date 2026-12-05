package com.projexa.coaching.homework.reminders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.events.JdbcDomainEventPublisher;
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
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HomeworkReminderEventPostgresTest {
    private record Database(JdbcTemplate jdbc,PlatformTransactionManager transactions) {}
    private record Fixture(UUID tenant,UUID batch,UUID student,UUID assignment,LocalDateTime dueAt) {}

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Homework reminder ledger tests require PostgreSQL in CI.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource ds=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(new JdbcTemplate(ds),new DataSourceTransactionManager(ds));
    }

    private Fixture fixture(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        UUID tenant=db.queryForObject(
                "insert into tenants(name,slug,status,timezone,contact_email) values(?,?,'ACTIVE','Asia/Kolkata',?) returning id",
                UUID.class,"Homework reminder "+suffix,"homework-reminder-"+suffix,
                "homework-reminder-"+suffix+"@example.test");
        UUID year=db.queryForObject(
                "insert into academic_years(tenant_id,name,start_date,end_date,status) values(?,?,current_date,current_date+365,'ACTIVE') returning id",
                UUID.class,tenant,"Year "+suffix);
        UUID classId=db.queryForObject(
                "insert into classes(tenant_id,name,active) values(?,?,true) returning id",
                UUID.class,tenant,"Class "+suffix);
        UUID batch=db.queryForObject(
                "insert into batches(tenant_id,academic_year_id,class_id,name,status) values(?,?,?,?,'ACTIVE') returning id",
                UUID.class,tenant,year,classId,"Batch "+suffix);
        UUID student=db.queryForObject(
                "insert into students(tenant_id,admission_number,first_name,phone,status) values(?,?,?,'+919000000011','ACTIVE') returning id",
                UUID.class,tenant,"HW-DUE-"+suffix,"Due Soon Student");
        db.update("insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
                tenant,student,year,classId,batch);
        LocalDateTime dueAt=LocalDateTime.now().plusHours(23);
        dueAt=dueAt.withNano((dueAt.getNano()/1000)*1000);
        UUID assignment=db.queryForObject(
                "insert into assignments(tenant_id,batch_id,title,due_at) values(?,?,?,?) returning id",
                UUID.class,tenant,batch,"Due soon assignment "+suffix,dueAt);
        UUID rule=db.queryForObject(
                "insert into automation_rules(tenant_id,name,trigger_event,active,cooldown_seconds,max_depth) values(?,?,?,true,0,5) returning id",
                UUID.class,tenant,"Homework due soon "+suffix,HomeworkReminderEventService.EVENT_TYPE);
        db.update("insert into automation_actions(rule_id,action_type,action_config,action_order) values(?,'SEND_WHATSAPP_TEMPLATE',?::jsonb,0)",
                rule,"{\"recipientMode\":\"STUDENT_PHONE\",\"studentIdPath\":\"studentId\",\"templateName\":\"homework_due_soon\",\"language\":\"en\",\"parameters\":{\"due_at\":\"dueAt\"}}");
        return new Fixture(tenant,batch,student,assignment,dueAt);
    }

    private HomeworkReminderEventService service(Database database,DomainEventPublisher publisher) {
        HomeworkReminderEventService target=new HomeworkReminderEventService(database.jdbc(),publisher);
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(database.transactions(),new AnnotationTransactionAttributeSource()));
        return (HomeworkReminderEventService)factory.getProxy();
    }

    private HomeworkReminderEventService.ReminderRequest request(Fixture f) {
        return new HomeworkReminderEventService.ReminderRequest(f.tenant(),f.assignment(),
                f.batch(),f.student(),f.dueAt(),1440,LocalDateTime.now());
    }

    private void cleanup(JdbcTemplate db,UUID tenant) {
        db.update("delete from outbox_events where tenant_id=? and event_type=?",
                tenant,HomeworkReminderEventService.EVENT_TYPE);
        db.update("delete from homework_reminder_events where tenant_id=?",tenant);
        db.update("delete from automation_actions where rule_id in (select id from automation_rules where tenant_id=?)",tenant);
        db.update("delete from automation_conditions where rule_id in (select id from automation_rules where tenant_id=?)",tenant);
        db.update("delete from automation_rules where tenant_id=?",tenant);
        db.update("delete from assignment_submissions where tenant_id=?",tenant);
        db.update("delete from assignments where tenant_id=?",tenant);
        db.update("delete from enrollments where tenant_id=?",tenant);
        db.update("delete from students where tenant_id=?",tenant);
        db.update("delete from batches where tenant_id=?",tenant);
        db.update("delete from classes where tenant_id=?",tenant);
        db.update("delete from academic_years where tenant_id=?",tenant);
        db.update("delete from tenants where id=?",tenant);
    }

    @Test void ledgerAndOutboxAreIdempotentAndTenantScoped() throws Exception {
        Database database=database();
        JdbcTemplate db=database.jdbc();
        Fixture f=fixture(db);
        try {
            HomeworkReminderEventService service=service(database,new JdbcDomainEventPublisher(db,new ObjectMapper()));
            assertTrue(service.publishReminder(request(f)));
            assertFalse(service.publishReminder(request(f)));
            assertEquals(1,db.queryForObject("select count(*) from homework_reminder_events where tenant_id=? and assignment_id=?",
                    Integer.class,f.tenant(),f.assignment()));
            assertEquals(1,db.queryForObject("select count(*) from outbox_events where tenant_id=? and event_type=? and aggregate_id=?",
                    Integer.class,f.tenant(),HomeworkReminderEventService.EVENT_TYPE,f.assignment()));
            String payload=db.queryForObject("select payload::text from outbox_events where tenant_id=? and event_type=? and aggregate_id=?",
                    String.class,f.tenant(),HomeworkReminderEventService.EVENT_TYPE,f.assignment());
            JsonNode json=new ObjectMapper().readTree(payload);
            assertEquals(f.student().toString(),json.get("studentId").asText());
            assertEquals(f.assignment().toString(),json.get("assignmentId").asText());
            assertEquals(f.batch().toString(),json.get("batchId").asText());
            assertEquals(f.student().toString(),json.get("_automationCooldownKey").asText());
            assertFalse(json.has("phone"));
        } finally {
            cleanup(db,f.tenant());
        }
    }

    @Test void outboxFailureRollsBackLedgerAndRetryCanPublish() {
        Database database=database();
        JdbcTemplate db=database.jdbc();
        Fixture f=fixture(db);
        try {
            JdbcDomainEventPublisher delegate=new JdbcDomainEventPublisher(db,new ObjectMapper());
            DomainEventPublisher failing=event -> {
                delegate.publish(event);
                throw new IllegalStateException("simulated outbox publication failure");
            };
            assertThrows(IllegalStateException.class,()->service(database,failing).publishReminder(request(f)));
            assertEquals(0,db.queryForObject("select count(*) from homework_reminder_events where tenant_id=?",
                    Integer.class,f.tenant()));
            assertEquals(0,db.queryForObject("select count(*) from outbox_events where tenant_id=? and event_type=?",
                    Integer.class,f.tenant(),HomeworkReminderEventService.EVENT_TYPE));
            assertTrue(service(database,delegate).publishReminder(request(f)));
        } finally {
            cleanup(db,f.tenant());
        }
    }

    @Test void changedAssignmentSnapshotAndInactiveEnrollmentAreSuppressed() {
        Database database=database();
        JdbcTemplate db=database.jdbc();
        Fixture f=fixture(db);
        try {
            HomeworkReminderEventService service=service(database,new JdbcDomainEventPublisher(db,new ObjectMapper()));
            db.update("update assignments set due_at=? where tenant_id=? and id=?",
                    f.dueAt().plusMinutes(1),f.tenant(),f.assignment());
            assertFalse(service.publishReminder(request(f)));
            db.update("update assignments set due_at=? where tenant_id=? and id=?",
                    f.dueAt(),f.tenant(),f.assignment());
            db.update("update enrollments set status='INACTIVE' where tenant_id=? and student_id=? and batch_id=?",
                    f.tenant(),f.student(),f.batch());
            assertFalse(service.publishReminder(request(f)));
            assertEquals(0,db.queryForObject("select count(*) from homework_reminder_events where tenant_id=?",
                    Integer.class,f.tenant()));
        } finally {
            cleanup(db,f.tenant());
        }
    }

    @Test void submittedHomeworkIsNotRecordedAsDueSoonReminder() {
        Database database=database();
        JdbcTemplate db=database.jdbc();
        Fixture f=fixture(db);
        try {
            db.update("""
                insert into assignment_submissions(id,tenant_id,assignment_id,student_id,submitted_at,status)
                values(?,?,?,?,CURRENT_TIMESTAMP,'SUBMITTED')
                """,UUID.randomUUID(),f.tenant(),f.assignment(),f.student());
            HomeworkReminderEventService service=service(database,new JdbcDomainEventPublisher(db,new ObjectMapper()));
            assertFalse(service.publishReminder(request(f)));
            assertEquals(0,db.queryForObject("select count(*) from homework_reminder_events where tenant_id=?",
                    Integer.class,f.tenant()));
            assertEquals(0,db.queryForObject("select count(*) from outbox_events where tenant_id=? and event_type=?",
                    Integer.class,f.tenant(),HomeworkReminderEventService.EVENT_TYPE));
        } finally {
            cleanup(db,f.tenant());
        }
    }

}
