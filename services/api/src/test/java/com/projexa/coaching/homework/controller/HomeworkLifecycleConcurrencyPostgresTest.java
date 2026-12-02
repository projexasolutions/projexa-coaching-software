package com.projexa.coaching.homework.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.flywaydb.core.Flyway;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HomeworkLifecycleConcurrencyPostgresTest {
    private record Database(DataSource dataSource, JdbcTemplate jdbc, PlatformTransactionManager transactions) {}
    private record Fixture(UUID tenant, UUID academicYear, UUID classId, UUID batch, UUID teacher, UUID student) {}

    private Database database() {
        String url = System.getenv("PHASE1_TEST_DATABASE_URL");
        assumeTrue(url != null && !url.isBlank(), "Homework lifecycle concurrency tests require PostgreSQL in CI.");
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
                UUID.class, "Homework concurrency " + suffix, "homework-" + suffix, "homework-" + suffix + "@example.test");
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
                UUID.class, tenant, "HW-" + suffix, "Student " + suffix);
        db.update("insert into teacher_batch_assignments(teacher_id,batch_id) values(?,?)", teacher, batch);
        db.update(
                "insert into enrollments(tenant_id,student_id,academic_year_id,class_id,batch_id,status) values(?,?,?,?,?,'ACTIVE')",
                tenant, student, year, classId, batch);
        return new Fixture(tenant, year, classId, batch, teacher, student);
    }

    private HomeworkController transactionalController(Database database) {
        HomeworkController target = new HomeworkController(database.jdbc());
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(database.transactions(), new AnnotationTransactionAttributeSource()));
        return (HomeworkController) factory.getProxy();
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
        db.update("delete from teacher_batch_assignments where teacher_id in (select id from teachers where tenant_id=?)", tenant);
        db.update("delete from enrollments where tenant_id=?", tenant);
        db.update("delete from students where tenant_id=?", tenant);
        db.update("delete from teachers where tenant_id=?", tenant);
        db.update("delete from batches where tenant_id=?", tenant);
        db.update("delete from classes where tenant_id=?", tenant);
        db.update("delete from academic_years where tenant_id=?", tenant);
        db.update("delete from tenants where id=?", tenant);
    }

    @Test
    void createWaitsForTeacherAssignmentReplacementAndRejectsRemovedAssignment() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        Fixture fixture = fixture(db);
        HomeworkController controller = transactionalController(database);
        TransactionTemplate tx = new TransactionTemplate(database.transactions());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch teacherLocked = new CountDownLatch(1);
        CountDownLatch releaseTeacher = new CountDownLatch(1);
        try {
            Future<?> replacement = executor.submit(() -> tx.executeWithoutResult(status -> {
                db.queryForList("select id from teachers where id=? and tenant_id=? for update",
                        UUID.class, fixture.teacher(), fixture.tenant());
                db.update("delete from teacher_batch_assignments where teacher_id=? and batch_id=?",
                        fixture.teacher(), fixture.batch());
                teacherLocked.countDown();
                await(releaseTeacher);
            }));
            assertTrue(teacherLocked.await(5, TimeUnit.SECONDS));

            CountDownLatch createStarted = new CountDownLatch(1);
            Future<?> create = executor.submit(() -> callAsTenant(fixture.tenant(), () -> {
                createStarted.countDown();
                controller.create(new HomeworkController.HomeworkRequest(
                        fixture.batch(), fixture.teacher(), "Concurrent homework", null, null));
            }));
            assertTrue(createStarted.await(5, TimeUnit.SECONDS));
            Thread.sleep(250);
            assertFalse(create.isDone(), "Create must wait for the teacher row lock before checking the assignment.");

            releaseTeacher.countDown();
            replacement.get(5, TimeUnit.SECONDS);
            ExecutionException failure = assertThrows(ExecutionException.class, () -> create.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, failure.getCause());
            assertEquals(0, db.queryForObject(
                    "select count(*) from assignments where tenant_id=? and title='Concurrent homework'",
                    Integer.class, fixture.tenant()));
        } finally {
            releaseTeacher.countDown();
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
            cleanup(db, fixture.tenant());
        }
    }

    @Test
    void gradingWaitsForStudentDeactivationAndRejectsTheNowInactiveStudent() throws Exception {
        Database database = database();
        JdbcTemplate db = database.jdbc();
        Fixture fixture = fixture(db);
        UUID assignment = db.queryForObject(
                "insert into assignments(tenant_id,batch_id,teacher_id,title) values(?,?,?,?) returning id",
                UUID.class, fixture.tenant(), fixture.batch(), fixture.teacher(), "Grade concurrency");
        HomeworkController controller = transactionalController(database);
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

            CountDownLatch gradeStarted = new CountDownLatch(1);
            Future<?> grade = executor.submit(() -> callAsTenant(fixture.tenant(), () -> {
                gradeStarted.countDown();
                controller.grade(assignment, fixture.student(),
                        new HomeworkController.SubmissionRequest(null, "GRADED", 10d, "review"));
            }));
            assertTrue(gradeStarted.await(5, TimeUnit.SECONDS));
            Thread.sleep(250);
            assertFalse(grade.isDone(), "Grading must wait for the student/enrollment eligibility row locks.");

            releaseStudent.countDown();
            deactivation.get(5, TimeUnit.SECONDS);
            ExecutionException failure = assertThrows(ExecutionException.class, () -> grade.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, failure.getCause());
            assertEquals(0, db.queryForObject(
                    "select count(*) from assignment_submissions where tenant_id=? and assignment_id=?",
                    Integer.class, fixture.tenant(), assignment));
        } finally {
            releaseStudent.countDown();
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
            cleanup(db, fixture.tenant());
        }
    }
}
