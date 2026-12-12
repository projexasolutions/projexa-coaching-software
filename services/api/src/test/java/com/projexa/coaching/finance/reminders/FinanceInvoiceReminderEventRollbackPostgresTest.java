package com.projexa.coaching.finance.reminders;

import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.events.JdbcDomainEventPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FinanceInvoiceReminderEventRollbackPostgresTest {
    private record TestDatabase(DataSource dataSource, JdbcTemplate jdbc) {}

    private TestDatabase database() {
        String url=System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url!=null&&url.contains("projexa_phase1")
            &&(url.contains("localhost")||url.contains("127.0.0.1")),
            "Finance rollback integration tests require the dedicated local projexa_phase1 database.");
        String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa");
        String password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
        Flyway.configure().dataSource(url,username,password).locations("classpath:db/migration")
            .cleanDisabled(true).load().migrate();
        DataSource ds=new DriverManagerDataSource(url,username,password);
        return new TestDatabase(ds,new JdbcTemplate(ds));
    }

    private FinanceInvoiceReminderEventService transactionalService(
            JdbcTemplate db, DomainEventPublisher publisher, PlatformTransactionManager manager) {
        ProxyFactory factory=new ProxyFactory(new FinanceInvoiceReminderEventService(db,publisher));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        return (FinanceInvoiceReminderEventService)factory.getProxy();
    }

    @Test void failedOutboxPublicationRollsBackLedgerAndAllowsRetry() {
        TestDatabase database=database();
        JdbcTemplate db=database.jdbc();
        UUID tenant=UUID.randomUUID(),student=UUID.randomUUID(),invoice=UUID.randomUUID();
        String suffix=UUID.randomUUID().toString().replace("-","");
        LocalDate due=LocalDate.now();
        BigDecimal amount=new BigDecimal("500.00");

        db.update("insert into tenants(id,name,slug,status,timezone,contact_email) values(?, ?, ?, 'ACTIVE','Asia/Kolkata',?)",
            tenant,"Reminder rollback test "+suffix,"reminder-rollback-"+suffix,"rollback-"+suffix+"@example.test");
        try {
            db.update("insert into students(id,tenant_id,admission_number,first_name,status) values(?,?,?,'Test Student','ACTIVE')",
                student,tenant,"rollback-"+suffix);
            db.update("insert into invoices(id,tenant_id,student_id,invoice_number,amount,paid_amount,due_date,status) values(?,?,?,?,?,0,?,'UNPAID')",
                invoice,tenant,student,"INV-"+suffix,amount,due);
            db.update("insert into automation_rules(tenant_id,name,trigger_event,active,cooldown_seconds,max_depth) values(?,?,?,true,0,5)",
                tenant,"Finance reminder rollback test","finance.invoice.reminder_due");

            var request=new FinanceInvoiceReminderEventService.ReminderRequest(
                tenant,invoice,student,"INV-"+suffix,amount,BigDecimal.ZERO,amount,due,"DUE",0,due);
            PlatformTransactionManager manager=new DataSourceTransactionManager(database.dataSource());
            DomainEventPublisher failingPublisher=event->{throw new IllegalStateException("Simulated outbox publication failure");};
            var failing=transactionalService(db,failingPublisher,manager);

            assertThrows(IllegalStateException.class,()->failing.publishReminder(request));
            assertEquals(0,db.queryForObject("""
                select count(*) from finance_invoice_reminder_events
                where tenant_id=? and invoice_id=? and reminder_kind='DUE' and reminder_date=?
                """,Integer.class,tenant,invoice,due),
                "The deduplication ledger must roll back when publication fails.");

            DomainEventPublisher realPublisher=new JdbcDomainEventPublisher(db,new ObjectMapper());
            var retry=transactionalService(db,realPublisher,manager);
            assertTrue(retry.publishReminder(request),"The same reminder must be eligible after rollback.");
            assertEquals(1,db.queryForObject("""
                select count(*) from finance_invoice_reminder_events
                where tenant_id=? and invoice_id=? and reminder_kind='DUE' and reminder_date=?
                """,Integer.class,tenant,invoice,due));
            assertEquals(1,db.queryForObject("""
                select count(*) from outbox_events
                where tenant_id=? and aggregate_id=? and event_type='finance.invoice.reminder_due'
                """,Integer.class,tenant,invoice));
        } finally {
            db.update("delete from outbox_events where tenant_id=?",tenant);
            db.update("delete from finance_invoice_reminder_events where tenant_id=?",tenant);
            db.update("delete from automation_rules where tenant_id=?",tenant);
            db.update("delete from invoices where tenant_id=?",tenant);
            db.update("delete from students where tenant_id=?",tenant);
            db.update("delete from tenants where id=?",tenant);
        }
    }
}
