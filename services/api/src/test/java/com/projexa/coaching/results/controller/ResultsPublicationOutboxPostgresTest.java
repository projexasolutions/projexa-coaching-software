package com.projexa.coaching.results.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.events.JdbcDomainEventPublisher;
import com.projexa.coaching.common.security.ResourceAccess;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

class ResultsPublicationOutboxPostgresTest {
    private record Database(JdbcTemplate jdbc,PlatformTransactionManager transactions) {}
    private record Fixture(UUID tenant,UUID exam,UUID studentOne,UUID studentTwo,UUID resultOne,UUID resultTwo) {}

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Results publication outbox tests require PostgreSQL in CI.");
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
          UUID.class,"Results outbox "+suffix,"results-outbox-"+suffix,"results-outbox-"+suffix+"@example.test");
        UUID year=db.queryForObject(
          "insert into academic_years(tenant_id,name,start_date,end_date,status) values(?,?,current_date,current_date+365,'ACTIVE') returning id",
          UUID.class,tenant,"Year "+suffix);
        UUID studentOne=db.queryForObject(
          "insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",
          UUID.class,tenant,"RES-1-"+suffix,"Result One");
        UUID studentTwo=db.queryForObject(
          "insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",
          UUID.class,tenant,"RES-2-"+suffix,"Result Two");
        UUID exam=db.queryForObject(
          "insert into exams(tenant_id,academic_year_id,name,exam_type,ends_at,status) values(?,?,?,'UNIT_TEST',current_timestamp-interval '1 day','LIVE') returning id",
          UUID.class,tenant,year,"Exam "+suffix);
        UUID resultOne=db.queryForObject(
          "insert into results(tenant_id,exam_id,student_id,total_marks,obtained_marks,percentage,rank,status) values(?,?,?,?,?,?,?,'DRAFT') returning id",
          UUID.class,tenant,exam,studentOne,100,80,80.0,1);
        UUID resultTwo=db.queryForObject(
          "insert into results(tenant_id,exam_id,student_id,total_marks,obtained_marks,percentage,rank,status) values(?,?,?,?,?,?,?,'DRAFT') returning id",
          UUID.class,tenant,exam,studentTwo,100,70,70.0,2);
        return new Fixture(tenant,exam,studentOne,studentTwo,resultOne,resultTwo);
    }

    private ResultsAnalyticsController controller(Database d,DomainEventPublisher publisher) {
        ResultsAnalyticsController target=new ResultsAnalyticsController(d.jdbc(),mock(ResourceAccess.class),publisher);
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(d.transactions(),new AnnotationTransactionAttributeSource()));
        return (ResultsAnalyticsController)factory.getProxy();
    }

    private void cleanup(JdbcTemplate db,UUID tenant) {
        db.update("delete from outbox_events where tenant_id=? and event_type='results.published'",tenant);
        db.update("delete from result_subjects where result_id in (select id from results where tenant_id=?)",tenant);
        db.update("delete from results where tenant_id=?",tenant);
        db.update("delete from exams where tenant_id=?",tenant);
        db.update("delete from students where tenant_id=?",tenant);
        db.update("delete from academic_years where tenant_id=?",tenant);
        db.update("delete from tenants where id=?",tenant);
    }

    @Test
    void publicationAndPerStudentEventsCommitTogetherAndAreNotRepublished() throws Exception {
        Database d=database();JdbcTemplate db=d.jdbc();Fixture f=fixture(db);
        TenantContextHolder.set(f.tenant());
        try {
            ResultsAnalyticsController controller=controller(d,new JdbcDomainEventPublisher(db,new ObjectMapper()));
            var response=controller.publish(f.exam());
            assertEquals(2,response.get("published"));
            assertEquals("COMPLETED",db.queryForObject("select status from exams where id=? and tenant_id=?",String.class,f.exam(),f.tenant()));
            assertEquals(2,db.queryForObject("select count(*) from results where tenant_id=? and exam_id=? and status='PUBLISHED'",Integer.class,f.tenant(),f.exam()));
            var rows=db.queryForList("select aggregate_type,aggregate_id,event_type,payload from outbox_events where tenant_id=? and event_type='results.published' and aggregate_type='EXAM_RESULT' order by aggregate_id",f.tenant());
            assertEquals(2,rows.size());
            ObjectMapper mapper=new ObjectMapper();
            for(var row:rows) {
                JsonNode payload=mapper.readTree(String.valueOf(row.get("payload")));
                assertEquals("results.published",row.get("event_type"));
                assertEquals(row.get("aggregate_id").toString(),payload.get("resultId").asText());
                assertEquals(f.exam().toString(),payload.get("examId").asText());
                assertEquals(payload.get("studentId").asText(),payload.get("_automationCooldownKey").asText());
                assertNotNull(payload.get("publishedAt"));
                assertFalse(payload.has("obtainedMarks"));
            }
            assertThrows(IllegalArgumentException.class,()->controller.publish(f.exam()));
            assertEquals(2,db.queryForObject("select count(*) from outbox_events where tenant_id=? and event_type='results.published'",Integer.class,f.tenant()));
        } finally {
            TenantContextHolder.clear();cleanup(db,f.tenant());
        }
    }

    @Test
    void outboxFailureRollsBackResultAndExamPublication() {
        Database d=database();JdbcTemplate db=d.jdbc();Fixture f=fixture(db);
        TenantContextHolder.set(f.tenant());
        try {
            JdbcDomainEventPublisher delegate=new JdbcDomainEventPublisher(db,new ObjectMapper());
            DomainEventPublisher failing=new DomainEventPublisher() {
                private int published;
                @Override public void publish(DomainEvent event) {
                    delegate.publish(event);
                    if(++published==2)throw new IllegalStateException("simulated results outbox failure");
                }
            };
            ResultsAnalyticsController controller=controller(d,failing);
            assertThrows(IllegalStateException.class,()->controller.publish(f.exam()));
            assertEquals("LIVE",db.queryForObject("select status from exams where id=? and tenant_id=?",String.class,f.exam(),f.tenant()));
            assertEquals(2,db.queryForObject("select count(*) from results where tenant_id=? and exam_id=? and status='DRAFT'",Integer.class,f.tenant(),f.exam()));
            assertEquals(0,db.queryForObject("select count(*) from outbox_events where tenant_id=? and event_type='results.published'",Integer.class,f.tenant()));
        } finally {
            TenantContextHolder.clear();cleanup(db,f.tenant());
        }
    }
}
