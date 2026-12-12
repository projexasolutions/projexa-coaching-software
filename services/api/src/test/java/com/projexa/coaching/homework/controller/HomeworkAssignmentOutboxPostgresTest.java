package com.projexa.coaching.homework.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.events.JdbcDomainEventPublisher;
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
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HomeworkAssignmentOutboxPostgresTest {
    private record Database(JdbcTemplate jdbc, PlatformTransactionManager transactions) {}
    private record Fixture(UUID tenant, UUID batch, UUID activeStudentOne, UUID activeStudentTwo) {}

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Homework assignment outbox tests require PostgreSQL in CI.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource dataSource=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(new JdbcTemplate(dataSource),new DataSourceTransactionManager(dataSource));
    }

    private Fixture fixture(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        UUID tenant=db.queryForObject(
          "insert into tenants(name,slug,status,timezone,contact_email) values(?,?,'ACTIVE','Asia/Kolkata',?) returning id",
          UUID.class,"Homework outbox "+suffix,"homework-outbox-"+suffix,"homework-outbox-"+suffix+"@example.test");
        UUID year=db.queryForObject(
          "insert into academic_years(tenant_id,name,start_date,end_date,status) values(?,?,current_date,current_date+365,'ACTIVE') returning id",
          UUID.class,tenant,"Year "+suffix);
        UUID classId=db.queryForObject(
          "insert into classes(tenant_id,name,active) values(?,?,true) returning id",
          UUID.class,tenant,"Class "+suffix);
        UUID batch=db.queryForObject(
          "insert into batches(tenant_id,academic_year_id,class_id,name,status) values(?,?,?,?,'ACTIVE') returning id",
          UUID.class,tenant,year,classId,"Batch "+suffix);
        UUID first=db.queryForObject(
          "insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",
          UUID.class,tenant,"HW-1-"+suffix,"Active One");
        UUID second=db.queryForObject(
          "insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",
          UUID.class,tenant,"HW-2-"+suffix,"Active Two");
        UUID inactive=db.queryForObject(
          "insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'INACTIVE') returning id",
          UUID.class,tenant,"HW-3-"+suffix,"Inactive");
        db.update("insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
          tenant,first,year,classId,batch);
        db.update("insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
          tenant,second,year,classId,batch);
        db.update("insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
          tenant,inactive,year,classId,batch);
        return new Fixture(tenant,batch,first,second);
    }

    private HomeworkController transactionalController(Database database,DomainEventPublisher publisher) {
        HomeworkController target=new HomeworkController(database.jdbc(),publisher);
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(database.transactions(),new AnnotationTransactionAttributeSource()));
        return (HomeworkController)factory.getProxy();
    }

    private void cleanup(JdbcTemplate db,UUID tenant) {
        db.update("delete from outbox_events where tenant_id=? and event_type='homework.assignment.assigned'",tenant);
        db.update("delete from assignment_submissions where tenant_id=?",tenant);
        db.update("delete from assignments where tenant_id=?",tenant);
        db.update("delete from enrollments where tenant_id=?",tenant);
        db.update("delete from students where tenant_id=?",tenant);
        db.update("delete from batches where tenant_id=?",tenant);
        db.update("delete from classes where tenant_id=?",tenant);
        db.update("delete from academic_years where tenant_id=?",tenant);
        db.update("delete from tenants where id=?",tenant);
    }

    @Test
    void assignmentAndPerStudentOutboxEventsCommitTogether() throws Exception {
        Database database=database();
        JdbcTemplate db=database.jdbc();
        Fixture fixture=fixture(db);
        TenantContextHolder.set(fixture.tenant());
        try {
            HomeworkController controller=transactionalController(database,new JdbcDomainEventPublisher(db,new ObjectMapper()));
            LocalDateTime dueAt=LocalDateTime.now().plusDays(3);
            var created=controller.create(new HomeworkController.HomeworkRequest(fixture.batch(),null,"Outbox assignment",null,dueAt));
            UUID assignmentId=(UUID)created.get("id");
            var rows=db.queryForList(
              "select aggregate_type,aggregate_id,event_type,payload from outbox_events where tenant_id=? and event_type='homework.assignment.assigned' and aggregate_id=? order by id",
              fixture.tenant(),assignmentId);
            assertEquals(2,rows.size(),"Only active enrolled students should receive assignment events.");
            ObjectMapper mapper=new ObjectMapper();
            for(var row:rows) {
                assertEquals("HOMEWORK_ASSIGNMENT",row.get("aggregate_type"));
                assertEquals(assignmentId,row.get("aggregate_id"));
                JsonNode payload=mapper.readTree(String.valueOf(row.get("payload")));
                assertEquals(assignmentId.toString(),payload.get("assignmentId").asText());
                assertEquals(fixture.batch().toString(),payload.get("batchId").asText());
                assertEquals(payload.get("studentId").asText(),payload.get("_automationCooldownKey").asText());
                assertNotNull(payload.get("dueAt"));
                assertTrue(payload.get("studentId").asText().equals(fixture.activeStudentOne().toString())
                    || payload.get("studentId").asText().equals(fixture.activeStudentTwo().toString()));
            }
        } finally {
            TenantContextHolder.clear();
            cleanup(db,fixture.tenant());
        }
    }

    @Test
    void outboxFailureRollsBackAssignmentAndEarlierStudentEvents() {
        Database database=database();
        JdbcTemplate db=database.jdbc();
        Fixture fixture=fixture(db);
        TenantContextHolder.set(fixture.tenant());
        try {
            JdbcDomainEventPublisher delegate=new JdbcDomainEventPublisher(db,new ObjectMapper());
            DomainEventPublisher failing= new DomainEventPublisher() {
                private int published;
                @Override public void publish(DomainEvent event) {
                    delegate.publish(event);
                    if(++published==2) throw new IllegalStateException("simulated outbox failure");
                }
            };
            HomeworkController controller=transactionalController(database,failing);
            assertThrows(IllegalStateException.class,()->controller.create(
                new HomeworkController.HomeworkRequest(fixture.batch(),null,"Rollback assignment",null,null)));
            assertEquals(0,db.queryForObject(
              "select count(*) from assignments where tenant_id=? and title='Rollback assignment'",
              Integer.class,fixture.tenant()));
            assertEquals(0,db.queryForObject(
              "select count(*) from outbox_events where tenant_id=? and event_type='homework.assignment.assigned'",
              Integer.class,fixture.tenant()));
        } finally {
            TenantContextHolder.clear();
            cleanup(db,fixture.tenant());
        }
    }
}
