package com.projexa.coaching.portal.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PortalHomeworkSubmissionConcurrencyPostgresTest {
    private record Database(DataSource dataSource, JdbcTemplate jdbc, PlatformTransactionManager transactions) {}
    private record Fixture(UUID tenant, UUID student, UUID assignment) {}

    private Database database() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && !url.isBlank(), "Portal homework concurrency tests require PostgreSQL in CI.");
        String username = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME", "projexa");
        String password = System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD", "integration-test-only");
        DataSource dataSource = new DriverManagerDataSource(url, username, password);
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        return new Database(dataSource, new JdbcTemplate(dataSource), new DataSourceTransactionManager(dataSource));
    }

    private Fixture fixture(JdbcTemplate db) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        UUID tenant = db.queryForObject(
                "insert into tenants(name,slug,status,timezone,contact_email) values(?,?,'ACTIVE','Asia/Kolkata',?) returning id",
                UUID.class, "Portal concurrency " + suffix, "portal-" + suffix, "portal-" + suffix + "@example.test");
        UUID year = db.queryForObject(
                "insert into academic_years(tenant_id,name,start_date,end_date,status) values(?,?,current_date,current_date+365,'ACTIVE') returning id",
                UUID.class, tenant, "Year " + suffix);
        UUID classId = db.queryForObject(
                "insert into classes(tenant_id,name,active) values(?,?,true) returning id",
                UUID.class, tenant, "Class " + suffix);
        UUID batch = db.queryForObject(
                "insert into batches(tenant_id,academic_year_id,class_id,name,status) values(?,?,?,?,'ACTIVE') returning id",
                UUID.class, tenant, year, classId, "Batch " + suffix);
        UUID teacher = db.queryForObject(
                "insert into teachers(tenant_id,first_name,status) values(?,?,'ACTIVE') returning id",
                UUID.class, tenant, "Teacher " + suffix);
        UUID student = db.queryForObject(
                "insert into students(tenant_id,admission_number,first_name,status) values(?,?,?,'ACTIVE') returning id",
                UUID.class, tenant, "PORTAL-" + suffix, "Student " + suffix);
        db.update("insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
                tenant, student, year, classId, batch);
        UUID assignment = db.queryForObject(
                "insert into assignments(tenant_id,batch_id,teacher_id,title,due_at) values(?,?,?,?,current_timestamp+interval '1 day') returning id",
                UUID.class, tenant, batch, teacher, "Portal submission " + suffix);
        return new Fixture(tenant, student, assignment);
    }

    private PortalController transactionalController(Database database, ResourceAccess access) {
        PortalController target = new PortalController(database.jdbc(), access);
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(database.transactions(), new AnnotationTransactionAttributeSource()));
        return (PortalController) factory.getProxy();
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for concurrency latch");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for concurrency latch", e);
        }
    }

    private void callAsTenant(UUID tenant, Runnable action) {
        TenantContextHolder.set(tenant);
        try { action.run(); }
        finally { TenantContextHolder.clear(); }
    }

    private void cleanup(JdbcTemplate db, UUID tenant) {
        db.update("delete from assignment_submissions where tenant_id=?", tenant);
        db.update("delete from assignments where tenant_id=?", tenant);
        db.update("delete from enrollments where tenant_id=?", tenant);
        db.update("delete from students where tenant_id=?", tenant);
        db.update("delete from teachers where tenant_id=?", tenant);
        db.update("delete from batches where tenant_id=?", tenant);
        db.update("delete from classes where tenant_id=?", tenant);
        db.update("delete from academic_years where tenant_id=?", tenant);
        db.update("delete from tenants where id=?", tenant);
    }

    @Test
    void submissionWaitsForStudentDeactivationAndRejectsInactiveStudent() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        Fixture fixture = fixture(db);
        ResourceAccess access = mock(ResourceAccess.class);
        var auth = new UsernamePasswordAuthenticationToken(
                fixture.student().toString(), null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));
        when(access.requireOwnStudent(eq(fixture.tenant()), eq(fixture.student()), any())).thenReturn(fixture.student());
        PortalController controller = transactionalController(database, access);
        TransactionTemplate tx = new TransactionTemplate(database.transactions());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch studentLocked = new CountDownLatch(1);
        CountDownLatch releaseStudent = new CountDownLatch(1);
        try {
            Future<?> deactivation = executor.submit(() -> tx.executeWithoutResult(status -> {
                db.queryForList("select id from students where id=? and tenant_id=? for update",
                        UUID.class, fixture.student(), fixture.tenant());
                db.update("update students set status='INACTIVE' where id=? and tenant_id=?",
                        fixture.student(), fixture.tenant());
                studentLocked.countDown();
                await(releaseStudent);
            }));
            assertTrue(studentLocked.await(5, TimeUnit.SECONDS));

            CountDownLatch submitStarted = new CountDownLatch(1);
            Future<?> submit = executor.submit(() -> callAsTenant(fixture.tenant(), () -> {
                submitStarted.countDown();
                controller.submitHomework(fixture.student(), fixture.assignment(), auth);
            }));
            assertTrue(submitStarted.await(5, TimeUnit.SECONDS));
            Thread.sleep(250);
            assertFalse(submit.isDone(), "Portal submission must wait for the active student row lock.");

            releaseStudent.countDown();
            deactivation.get(5, TimeUnit.SECONDS);
            ExecutionException failure = assertThrows(ExecutionException.class, () -> submit.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, failure.getCause());
            assertEquals(0, db.queryForObject(
                    "select count(*) from assignment_submissions where tenant_id=? and assignment_id=? and student_id=?",
                    Integer.class, fixture.tenant(), fixture.assignment(), fixture.student()));
        } finally {
            releaseStudent.countDown();
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
            cleanup(db, fixture.tenant());
        }
    }
}
