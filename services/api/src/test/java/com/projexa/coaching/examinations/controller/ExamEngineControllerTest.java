package com.projexa.coaching.examinations.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExamEngineControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID EXAM=UUID.fromString("80000000-0000-0000-0000-000000000001");
  private static final UUID ATTEMPT=UUID.fromString("81000000-0000-0000-0000-000000000001");
  private static final UUID STUDENT=UUID.fromString("82000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;
  private ResourceAccess access;
  private ExamEngineController controller;
  private Authentication auth;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);access=mock(ResourceAccess.class);auth=mock(Authentication.class);controller=new ExamEngineController(db,access);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void rejectsSubmissionAfterExamCompletionEvenWhenNoEndTimeWasConfigured(){
    Map<String,Object> attemptReference=Map.of("exam_id",EXAM);
    Map<String,Object> exam=Map.of("status","COMPLETED");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(attemptReference).thenReturn(exam);
    assertThrows(IllegalArgumentException.class,()->controller.submit(ATTEMPT,new ExamEngineController.SubmitAttempt(Map.of()),auth));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void allowsSubmissionOnlyWhileExamRemainsScheduledOrLive(){
    Map<String,Object> attemptReference=Map.of("exam_id",EXAM);
    Map<String,Object> exam=Map.of("status","LIVE");
    Map<String,Object> attempt=Map.of("exam_id",EXAM,"student_id",STUDENT,"status","IN_PROGRESS");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(attemptReference).thenReturn(exam).thenReturn(attempt);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    var result=controller.submit(ATTEMPT,new ExamEngineController.SubmitAttempt(Map.of()),auth);
    @SuppressWarnings("unchecked") Map<String,Object> body=(Map<String,Object>)result.getBody();
    assertEquals("SUBMITTED",body.get("status"));
    verify(db).update(contains("update exam_attempts set score"),any(Object[].class));
  }
  @Test void submitLocksExamBeforeAttemptToSerializeAgainstResultGeneration(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("exam_id",EXAM)).thenReturn(Map.of("status","LIVE")).thenReturn(Map.of("exam_id",EXAM,"student_id",STUDENT,"status","IN_PROGRESS"));
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    controller.submit(ATTEMPT,new ExamEngineController.SubmitAttempt(Map.of()),auth);
    org.mockito.InOrder order=inOrder(db);
    order.verify(db).queryForMap(contains("select exam_id from exam_attempts"),any(Object[].class));
    order.verify(db).queryForMap(contains("from exams"),any(Object[].class));
    order.verify(db).queryForMap(contains("from exam_attempts"),any(Object[].class));
  }

  @Test void startLocksStudentAndEnrollmentEligibilityRows(){
    Map<String,Object> exam=new HashMap<>();exam.put("status","LIVE");exam.put("academic_year_id",UUID.randomUUID());exam.put("starts_at",null);exam.put("ends_at",null);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(exam);
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(List.of(STUDENT));
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
    when(db.query(anyString(),any(org.springframework.jdbc.core.RowMapper.class),any(Object[].class))).thenReturn(List.of());
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    controller.start(EXAM,new ExamEngineController.StartAttempt(STUDENT),auth);
    org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
    verify(db).queryForList(sql.capture(),eq(UUID.class),any(Object[].class));
    assertTrue(sql.getValue().contains("for share of s, e"));
  }
}
