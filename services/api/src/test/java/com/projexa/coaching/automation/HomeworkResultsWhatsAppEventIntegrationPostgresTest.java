package com.projexa.coaching.automation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.service.AutomationEngine;
import com.projexa.coaching.automation.service.AutomationExecutionService;
import com.projexa.coaching.common.events.JdbcDomainEventPublisher;
import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import com.projexa.coaching.homework.controller.HomeworkController;
import com.projexa.coaching.homework.reminders.HomeworkReminderEventService;
import com.projexa.coaching.results.controller.ResultsAnalyticsController;
import com.projexa.coaching.whatsapp.WhatsAppMessageQueueService;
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
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HomeworkResultsWhatsAppEventIntegrationPostgresTest {
    private record Database(JdbcTemplate jdbc,PlatformTransactionManager transactions) {}
    private record Fixture(UUID tenant,UUID batch,UUID student,UUID parent,UUID exam) {}

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Homework/results automation integration tests require PostgreSQL in CI.");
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
          UUID.class,"Event integration "+suffix,"event-integration-"+suffix,"event-integration-"+suffix+"@example.test");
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
          "insert into students(tenant_id,admission_number,first_name,last_name,phone,status) values(?,?,?,?,?,'ACTIVE') returning id",
          UUID.class,tenant,"EV-"+suffix,"Asha","Pote","+919000000001");
        UUID parent=db.queryForObject(
          "insert into parents(tenant_id,first_name,last_name,phone) values(?,?,?,?) returning id",
          UUID.class,tenant,"Guardian","Pote","+919000000002");
        db.update("insert into student_parents(tenant_id,student_id,parent_id,relation,is_primary) values(?,?,?,'MOTHER',true)",
          tenant,student,parent);
        db.update("insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
          tenant,student,year,classId,batch);
        UUID exam=db.queryForObject(
          "insert into exams(tenant_id,academic_year_id,name,exam_type,ends_at,status) values(?,?,?,'UNIT_TEST',current_timestamp-interval '1 day','LIVE') returning id",
          UUID.class,tenant,year,"Exam "+suffix);
        db.update("insert into results(tenant_id,exam_id,student_id,total_marks,obtained_marks,percentage,rank,status) values(?,?,?,?,?,?,?,'DRAFT')",
          tenant,exam,student,100,85,85.0,1);
        return new Fixture(tenant,batch,student,parent,exam);
    }

    private HomeworkController homeworkController(Database d,JdbcDomainEventPublisher publisher) {
        HomeworkController target=new HomeworkController(d.jdbc(),publisher);
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(d.transactions(),new AnnotationTransactionAttributeSource()));
        return (HomeworkController)factory.getProxy();
    }

    private HomeworkReminderEventService reminderService(Database d,JdbcDomainEventPublisher publisher) {
        HomeworkReminderEventService target=new HomeworkReminderEventService(d.jdbc(),publisher);
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(d.transactions(),new AnnotationTransactionAttributeSource()));
        return (HomeworkReminderEventService)factory.getProxy();
    }

    private ResultsAnalyticsController resultsController(Database d,JdbcDomainEventPublisher publisher) {
        ResultsAnalyticsController target=new ResultsAnalyticsController(d.jdbc(),mock(ResourceAccess.class),publisher);
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(d.transactions(),new AnnotationTransactionAttributeSource()));
        return (ResultsAnalyticsController)factory.getProxy();
    }

    private UUID createRule(JdbcTemplate db,UUID tenant,String eventType,String actionConfig) {
        UUID rule=db.queryForObject(
          "insert into automation_rules(tenant_id,name,trigger_event,active,cooldown_seconds,max_depth) values(?,?,?,true,0,5) returning id",
          UUID.class,tenant,"WhatsApp "+eventType,eventType);
        db.update("insert into automation_actions(rule_id,action_type,action_config,action_order) values(?,'SEND_WHATSAPP_TEMPLATE',?::jsonb,0)",
          rule,actionConfig);
        return rule;
    }

    private void cleanup(JdbcTemplate db,UUID tenant) {
        db.update("delete from automation_run_actions where run_id in (select id from automation_runs where tenant_id=?)",tenant);
        db.update("delete from automation_runs where tenant_id=?",tenant);
        db.update("delete from automation_actions where rule_id in (select id from automation_rules where tenant_id=?)",tenant);
        db.update("delete from automation_conditions where rule_id in (select id from automation_rules where tenant_id=?)",tenant);
        db.update("delete from automation_rules where tenant_id=?",tenant);
        db.update("delete from outbox_events where tenant_id=? and event_type in ('homework.assignment.assigned','homework.assignment.due_soon','results.published')",tenant);
        db.update("delete from homework_reminder_events where tenant_id=?",tenant);
        db.update("delete from assignment_submissions where tenant_id=?",tenant);
        db.update("delete from assignments where tenant_id=?",tenant);
        db.update("delete from result_subjects where result_id in (select id from results where tenant_id=?)",tenant);
        db.update("delete from results where tenant_id=?",tenant);
        db.update("delete from exams where tenant_id=?",tenant);
        db.update("delete from student_parents where tenant_id=?",tenant);
        db.update("delete from enrollments where tenant_id=?",tenant);
        db.update("delete from students where tenant_id=?",tenant);
        db.update("delete from parents where tenant_id=?",tenant);
        db.update("delete from batches where tenant_id=?",tenant);
        db.update("delete from classes where tenant_id=?",tenant);
        db.update("delete from academic_years where tenant_id=?",tenant);
        db.update("delete from tenants where id=?",tenant);
    }

    @Test
    void homeworkAndResultsOutboxEventsReachExistingAutomationAndMockQueue() throws Exception {
        Database d=database();JdbcTemplate db=d.jdbc();Fixture f=fixture(db);
        TenantContextHolder.set(f.tenant());
        WhatsAppMessageQueueService queue=mock(WhatsAppMessageQueueService.class);
        when(queue.enqueue(eq(f.tenant()),any(WhatsAppMessageQueueService.EnqueueRequest.class)))
          .thenAnswer(invocation->new WhatsAppMessageQueueService.QueueResult(UUID.randomUUID(),"PENDING_POLICY",false));
        ObjectMapper mapper=new ObjectMapper();
        JdbcDomainEventPublisher publisher=new JdbcDomainEventPublisher(db,mapper);
        try {
            LocalDateTime dueAt=LocalDateTime.now().plusHours(23);
            dueAt=dueAt.withNano((dueAt.getNano()/1000)*1000);
            homeworkController(d,publisher).create(new HomeworkController.HomeworkRequest(f.batch(),null,"Integration homework",null,dueAt));
            resultsController(d,publisher).publish(f.exam());

            UUID assignment=db.queryForObject("select id from assignments where tenant_id=? and title=?",
                UUID.class,f.tenant(),"Integration homework");
            createRule(db,f.tenant(),"homework.assignment.due_soon",
              "{\\"recipientMode\\":\\"PRIMARY_GUARDIAN_PHONE\\",\\"studentIdPath\\":\\"studentId\\",\\"templateName\\":\\"homework_due_soon\\",\\"language\\":\\"en\\",\\"parameters\\":{\\"student_name\\":\\"student.name\\",\\"due_at\\":\\"dueAt\\"}}");
            assertTrue(reminderService(d,publisher).publishReminder(
              new HomeworkReminderEventService.ReminderRequest(f.tenant(),assignment,f.batch(),f.student(),
                dueAt,1440,LocalDateTime.now())));

            List<Map<String,Object>> outbox=db.queryForList(
              "select id,event_type,payload from outbox_events where tenant_id=? and event_type in ('homework.assignment.assigned','homework.assignment.due_soon','results.published') order by event_type",
              f.tenant());
            assertEquals(3,outbox.size());

            UUID homeworkRule=createRule(db,f.tenant(),"homework.assignment.assigned",
              "{\"recipientMode\":\"PRIMARY_GUARDIAN_PHONE\",\"studentIdPath\":\"studentId\",\"templateName\":\"homework_assigned\",\"language\":\"en\",\"parameters\":{\"student_name\":\"student.name\",\"due_at\":\"dueAt\"}}");
            UUID resultsRule=createRule(db,f.tenant(),"results.published",
              "{\"recipientMode\":\"STUDENT_PHONE\",\"studentIdPath\":\"studentId\",\"templateName\":\"results_published\",\"language\":\"en\",\"parameters\":{\"student_name\":\"student.name\",\"exam_id\":\"examId\"}}");

            AutomationExecutionService engine=new AutomationExecutionService(
              db,mapper,new AutomationEngine(),d.transactions(),queue);
            Map<String,Object> payloads=new HashMap<>();
            Map<String,String> eventIds=new HashMap<>();
            for(Map<String,Object> row:outbox) {
                String eventType=String.valueOf(row.get("event_type"));
                payloads.put(eventType,mapper.readValue(String.valueOf(row.get("payload")),new TypeReference<Map<String,Object>>(){}));
                eventIds.put(eventType,String.valueOf(row.get("id")));
            }

            engine.executeEvent(f.tenant(),"homework.assignment.assigned",eventIds.get("homework.assignment.assigned"),payloads.get("homework.assignment.assigned"));
            engine.executeEvent(f.tenant(),"homework.assignment.due_soon",eventIds.get("homework.assignment.due_soon"),payloads.get("homework.assignment.due_soon"));
            engine.executeEvent(f.tenant(),"results.published",eventIds.get("results.published"),payloads.get("results.published"));
            // Simulate Rabbit redelivery of the same outbox event IDs.
            engine.executeEvent(f.tenant(),"homework.assignment.assigned",eventIds.get("homework.assignment.assigned"),payloads.get("homework.assignment.assigned"));
            engine.executeEvent(f.tenant(),"homework.assignment.due_soon",eventIds.get("homework.assignment.due_soon"),payloads.get("homework.assignment.due_soon"));
            engine.executeEvent(f.tenant(),"results.published",eventIds.get("results.published"),payloads.get("results.published"));

            var captured=org.mockito.ArgumentCaptor.forClass(WhatsAppMessageQueueService.EnqueueRequest.class);
            verify(queue,times(3)).enqueue(eq(f.tenant()),captured.capture());
            Map<String,WhatsAppMessageQueueService.EnqueueRequest> byTemplate=new HashMap<>();
            for(var request:captured.getAllValues())byTemplate.put(request.templateName(),request);
            var homeworkRequest=byTemplate.get("homework_assigned");
            var dueSoonRequest=byTemplate.get("homework_due_soon");
            var resultsRequest=byTemplate.get("results_published");
            assertNotNull(homeworkRequest);
            assertNotNull(dueSoonRequest);
            assertNotNull(resultsRequest);
            assertEquals("+919000000002",homeworkRequest.recipientE164());
            assertEquals("PRIMARY_GUARDIAN",homeworkRequest.recipientOwnerType());
            assertEquals(f.student(),homeworkRequest.recipientStudentId());
            assertEquals(f.parent(),homeworkRequest.recipientParentId());
            assertEquals("Asha Pote",homeworkRequest.parameters().get("student_name"));
            assertEquals(dueAt.toString(),homeworkRequest.parameters().get("due_at"));
            assertEquals(1,db.queryForObject("select count(*) from assignments where tenant_id=? and id=?",
                Integer.class,f.tenant(),homeworkRequest.assignmentId()));
            assertEquals(f.batch(),homeworkRequest.assignmentBatchId());
            assertEquals(dueAt,homeworkRequest.assignmentDueAt());
            assertEquals("+919000000002",dueSoonRequest.recipientE164());
            assertEquals("PRIMARY_GUARDIAN",dueSoonRequest.recipientOwnerType());
            assertEquals(f.student(),dueSoonRequest.recipientStudentId());
            assertEquals(f.parent(),dueSoonRequest.recipientParentId());
            assertEquals("Asha Pote",dueSoonRequest.parameters().get("student_name"));
            assertEquals(dueAt.toString(),dueSoonRequest.parameters().get("due_at"));
            assertEquals(assignment,dueSoonRequest.assignmentId());
            assertEquals(f.batch(),dueSoonRequest.assignmentBatchId());
            assertEquals(dueAt,dueSoonRequest.assignmentDueAt());
            assertEquals("+919000000001",resultsRequest.recipientE164());
            assertEquals("STUDENT",resultsRequest.recipientOwnerType());
            assertEquals(f.student(),resultsRequest.recipientStudentId());
            assertNull(resultsRequest.recipientParentId());
            assertEquals("Asha Pote",resultsRequest.parameters().get("student_name"));
            assertEquals(f.exam().toString(),resultsRequest.parameters().get("exam_id"));
            assertNull(resultsRequest.assignmentId());assertNull(resultsRequest.assignmentBatchId());assertNull(resultsRequest.assignmentDueAt());
            assertEquals(3,db.queryForObject("select count(*) from automation_runs where tenant_id=? and status='SUCCESS'",Integer.class,f.tenant()));
        } finally {
            TenantContextHolder.clear();
            cleanup(db,f.tenant());
        }
    }
}
