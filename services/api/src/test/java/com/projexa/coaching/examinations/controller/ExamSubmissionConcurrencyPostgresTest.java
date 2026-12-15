package com.projexa.coaching.examinations.controller;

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
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

class ExamSubmissionConcurrencyPostgresTest {
  private record Db(JdbcTemplate jdbc,PlatformTransactionManager tx) {}
  private record Fixture(UUID tenant,UUID student,UUID subject,UUID exam,UUID question,UUID attempt) {}
  private Db database(){
    String url=System.getenv("PHASE1_TEST_DATABASE_URL");
    assumeTrue(url!=null&&!url.isBlank(),"PostgreSQL is required in CI.");
    DataSource ds=new DriverManagerDataSource(url,System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa"),System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only"));
    Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
    return new Db(new JdbcTemplate(ds),new DataSourceTransactionManager(ds));
  }
  private Fixture fixture(JdbcTemplate db){
    String s=UUID.randomUUID().toString().replace("-","");
    UUID tenant=db.queryForObject("insert into tenants(name,slug,status,timezone,contact_email) values(?,?,'ACTIVE','Asia/Kolkata',?) returning id",UUID.class,"Exam concurrency "+s,"exam-"+s,"exam-"+s+"@example.test");
    UUID year=db.queryForObject("insert into academic_years(tenant_id,name,start_date,end_date,status) values(?,?,current_date,current_date+365,'ACTIVE') returning id",UUID.class,tenant,"Year "+s);
    UUID student=db.queryForObject("insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",UUID.class,tenant,"EX-"+s,"Student");
    UUID subject=db.queryForObject("insert into subjects(tenant_id,name,active) values(?,?,true) returning id",UUID.class,tenant,"Subject "+s);
    UUID exam=db.queryForObject("insert into exams(tenant_id,academic_year_id,name,exam_type,status) values(?,?,?,'UNIT_TEST','LIVE') returning id",UUID.class,tenant,year,"Exam "+s);
    db.update("insert into exam_subjects(tenant_id,exam_id,subject_id,max_marks,pass_marks,negative_marking) values(?,?,?,?,?,0)",tenant,exam,subject,10,0);
    UUID question=db.queryForObject("insert into questions(tenant_id,subject_id,text,question_type,marks,active) values(?,?,?,'MCQ_SINGLE',10,true) returning id",UUID.class,tenant,subject,"Question "+s);
    db.update("insert into question_options(question_id,option_text,is_correct,display_order) values(?,?,true,1)",question,"A");
    db.update("insert into exam_questions(tenant_id,exam_id,question_id,subject_id,display_order) values(?,?,?,?,1)",tenant,exam,question,subject);
    UUID attempt=db.queryForObject("insert into exam_attempts(tenant_id,exam_id,student_id,started_at,status) values(?,?,?,current_timestamp,'IN_PROGRESS') returning id",UUID.class,tenant,exam,student);
    return new Fixture(tenant,student,subject,exam,question,attempt);
  }
  private ExamEngineController controller(Db d){
    ExamEngineController target=new ExamEngineController(d.jdbc(),mock(ResourceAccess.class));
    ProxyFactory p=new ProxyFactory(target);p.setProxyTargetClass(true);p.addAdvice(new TransactionInterceptor(d.tx(),new AnnotationTransactionAttributeSource()));
    return (ExamEngineController)p.getProxy();
  }
  private void await(CountDownLatch l){try{if(!l.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Latch timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}}
  private void cleanup(JdbcTemplate db,Fixture f){
    db.update("delete from attempt_answers where attempt_id=?",f.attempt());
    db.update("delete from exam_attempts where tenant_id=?",f.tenant());
    db.update("delete from exam_questions where tenant_id=?",f.tenant());
    db.update("delete from question_options where question_id=?",f.question());
    db.update("delete from questions where tenant_id=?",f.tenant());
    db.update("delete from exam_subjects where tenant_id=?",f.tenant());
    db.update("delete from exams where tenant_id=?",f.tenant());
    db.update("delete from subjects where tenant_id=?",f.tenant());
    db.update("delete from students where tenant_id=?",f.tenant());
    db.update("delete from academic_years where tenant_id=?",f.tenant());
    db.update("delete from tenants where id=?",f.tenant());
  }
  @Test void submitWaitsForExamFinalizationAndRejectsAfterCompletion() throws Exception {
    Db d=database();JdbcTemplate db=d.jdbc();Fixture f=fixture(db);ExamEngineController controller=controller(d);
    TransactionTemplate tx=new TransactionTemplate(d.tx());ExecutorService pool=Executors.newFixedThreadPool(2);
    CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);
    try{
      Future<?> finalize=pool.submit(()->tx.executeWithoutResult(status->{
        db.queryForList("select id from exams where id=? and tenant_id=? for update",UUID.class,f.exam(),f.tenant());
        db.update("update exams set status='COMPLETED' where id=? and tenant_id=?",f.exam(),f.tenant());
        locked.countDown();await(release);
      }));
      assertTrue(locked.await(5,TimeUnit.SECONDS));
      CountDownLatch started=new CountDownLatch(1);
      Future<?> submit=pool.submit(()->{
        TenantContextHolder.set(f.tenant());
        try{started.countDown();controller.submit(f.attempt(),new ExamEngineController.SubmitAttempt(Map.of(f.question().toString(),"A")),null);}
        finally{TenantContextHolder.clear();}
      });
      assertTrue(started.await(5,TimeUnit.SECONDS));Thread.sleep(250);
      assertFalse(submit.isDone(),"Submit must wait for the exam lock before attempt lock.");
      release.countDown();finalize.get(5,TimeUnit.SECONDS);
      ExecutionException failure=assertThrows(ExecutionException.class,()->submit.get(5,TimeUnit.SECONDS));
      assertInstanceOf(IllegalArgumentException.class,failure.getCause());
      assertEquals("COMPLETED",db.queryForObject("select status from exams where id=? and tenant_id=?",String.class,f.exam(),f.tenant()));
      assertEquals("IN_PROGRESS",db.queryForObject("select status from exam_attempts where id=? and tenant_id=?",String.class,f.attempt(),f.tenant()));
      assertEquals(0,db.queryForObject("select count(*) from attempt_answers where attempt_id=?",Integer.class,f.attempt()));
    }finally{release.countDown();pool.shutdownNow();pool.awaitTermination(5,TimeUnit.SECONDS);cleanup(db,f);}
  }
}
