package com.projexa.coaching.finance.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;

class FinancePaymentVerificationPostgresTest {
    private record Database(DataSource dataSource,JdbcTemplate jdbc) {}

    private Database database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&!url.isBlank(),"Finance verification concurrency tests require PostgreSQL in CI.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        DataSource ds=new DriverManagerDataSource(url,username,password);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(ds,new JdbcTemplate(ds));
    }

    private UUID tenant(JdbcTemplate db) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("insert into tenants(name,slug,status,timezone,contact_email) values(?,?,'ACTIVE','Asia/Kolkata',?) returning id",
                UUID.class,"Finance verify concurrency "+suffix,"finance-verify-"+suffix,"finance-verify-"+suffix+"@example.test");
    }

    private UUID student(JdbcTemplate db,UUID tenant) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",
                UUID.class,tenant,"verify-"+suffix,"Verify Student");
    }

    private UUID invoice(JdbcTemplate db,UUID tenant,UUID student,BigDecimal amount) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        return db.queryForObject("insert into invoices(tenant_id,student_id,invoice_number,amount,paid_amount,due_date,status) values(?,?,?,?,0,?,'UNPAID') returning id",
                UUID.class,tenant,student,"VERIFY-"+suffix,amount,LocalDate.now().plusDays(30));
    }

    private UUID payment(JdbcTemplate db,UUID tenant,UUID invoice,BigDecimal amount,String key) {
        return db.queryForObject("insert into payments(tenant_id,invoice_id,amount,gateway,status,idempotency_key) values(?,?,?,'MANUAL','PENDING',?) returning id",
                UUID.class,tenant,invoice,amount,key);
    }

    private FinanceController transactionalController(Database database) {
        JdbcTemplate db=database.jdbc();
        DomainEventPublisher publisher=new JdbcDomainEventPublisher(db,new ObjectMapper());
        FinanceController target=new FinanceController(db,mock(ResourceAccess.class),publisher);
        PlatformTransactionManager manager=new DataSourceTransactionManager(database.dataSource());
        ProxyFactory factory=new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        return (FinanceController)factory.getProxy();
    }

    private Map<String,Object> verify(FinanceController controller,UUID tenant,UUID payment) {
        TenantContextHolder.set(tenant);
        try { return controller.verifyPayment(payment); }
        finally { TenantContextHolder.clear(); }
    }

    private void cleanup(JdbcTemplate db,UUID tenant) {
        db.update("delete from outbox_events where tenant_id=?",tenant);
        db.update("delete from receipts where payment_id in (select id from payments where tenant_id=?)",tenant);
        db.update("delete from payments where tenant_id=?",tenant);
        db.update("delete from invoices where tenant_id=?",tenant);
        db.update("delete from students where tenant_id=?",tenant);
        db.update("delete from tenants where id=?",tenant);
    }

    @Test void concurrentVerificationOfSamePaymentIsIdempotent() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),student=student(db,tenant);
        UUID invoice=invoice(db,tenant,student,BigDecimal.valueOf(500));UUID payment=payment(db,tenant,invoice,BigDecimal.valueOf(100),"same-payment-"+UUID.randomUUID());
        FinanceController controller=transactionalController(database);ExecutorService executor=Executors.newFixedThreadPool(2);
        CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
        try {
            Callable<Map<String,Object>> task=()->{ready.countDown();if(!start.await(5,TimeUnit.SECONDS))throw new TimeoutException();return verify(controller,tenant,payment);};
            Future<Map<String,Object>> first=executor.submit(task),second=executor.submit(task);
            assertTrue(ready.await(5,TimeUnit.SECONDS));start.countDown();
            Map<String,Object> a=first.get(10,TimeUnit.SECONDS),b=second.get(10,TimeUnit.SECONDS);
            assertEquals("SUCCESS",a.get("status"));assertEquals("SUCCESS",b.get("status"));
            assertEquals(1,db.queryForObject("select count(*) from receipts where tenant_id=? and payment_id=?",Integer.class,tenant,payment));
            assertEquals(new BigDecimal("100.00"),db.queryForObject("select paid_amount from invoices where id=? and tenant_id=?",BigDecimal.class,invoice,tenant));
            assertEquals("PARTIALLY_PAID",db.queryForObject("select status from invoices where id=? and tenant_id=?",String.class,invoice,tenant));
            assertEquals(1,db.queryForObject("select count(*) from outbox_events where tenant_id=? and aggregate_id=? and event_type='finance.payment.confirmed'",Integer.class,tenant,payment));
        } finally { start.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }

    @Test void concurrentPartialPaymentsCannotOversubscribeInvoiceBalance() throws Exception {
        Database database=database();JdbcTemplate db=database.jdbc();UUID tenant=tenant(db),student=student(db,tenant);
        UUID invoice=invoice(db,tenant,student,BigDecimal.valueOf(500));
        UUID firstPayment=payment(db,tenant,invoice,BigDecimal.valueOf(300),"partial-a-"+UUID.randomUUID());
        UUID secondPayment=payment(db,tenant,invoice,BigDecimal.valueOf(300),"partial-b-"+UUID.randomUUID());
        FinanceController controller=transactionalController(database);ExecutorService executor=Executors.newFixedThreadPool(2);
        CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
        try {
            Callable<Map<String,Object>> first=()->{ready.countDown();if(!start.await(5,TimeUnit.SECONDS))throw new TimeoutException();return verify(controller,tenant,firstPayment);};
            Callable<Map<String,Object>> second=()->{ready.countDown();if(!start.await(5,TimeUnit.SECONDS))throw new TimeoutException();return verify(controller,tenant,secondPayment);};
            Future<Map<String,Object>> a=executor.submit(first),b=executor.submit(second);
            assertTrue(ready.await(5,TimeUnit.SECONDS));start.countDown();
            int successes=0,failures=0;
            for(Future<Map<String,Object>> future:List.of(a,b)) {
                try { assertEquals("SUCCESS",future.get(10,TimeUnit.SECONDS).get("status"));successes++; }
                catch(ExecutionException expected) { assertTrue(expected.getCause() instanceof RuntimeException);failures++; }
            }
            assertEquals(1,successes);assertEquals(1,failures);
            assertEquals(new BigDecimal("300.00"),db.queryForObject("select paid_amount from invoices where id=? and tenant_id=?",BigDecimal.class,invoice,tenant));
            assertEquals("PARTIALLY_PAID",db.queryForObject("select status from invoices where id=? and tenant_id=?",String.class,invoice,tenant));
            assertEquals(1,db.queryForObject("select count(*) from payments where tenant_id=? and invoice_id=? and status='SUCCESS'",Integer.class,tenant,invoice));
            assertEquals(1,db.queryForObject("select count(*) from payments where tenant_id=? and invoice_id=? and status='PENDING'",Integer.class,tenant,invoice));
            assertEquals(1,db.queryForObject("select count(*) from receipts where tenant_id=?",Integer.class,tenant));
            assertEquals(1,db.queryForObject("select count(*) from outbox_events where tenant_id=? and event_type='finance.payment.confirmed'",Integer.class,tenant));
        } finally { start.countDown();executor.shutdownNow();cleanup(db,tenant); }
    }
}
