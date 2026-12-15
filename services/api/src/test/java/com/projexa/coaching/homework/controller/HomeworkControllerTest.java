package com.projexa.coaching.homework.controller;

import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HomeworkControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID ASSIGNMENT=UUID.fromString("70000000-0000-0000-0000-000000000001");
  private static final UUID BATCH=UUID.fromString("50000000-0000-0000-0000-000000000001");
  private static final UUID OTHER_BATCH=UUID.fromString("50000000-0000-0000-0000-000000000002");
  private static final UUID STUDENT=UUID.fromString("60000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;
  private DomainEventPublisher events;
  private HomeworkController controller;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);events=mock(DomainEventPublisher.class);controller=new HomeworkController(db,events);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void gradeUsesEightInsertParametersAndTenantGuardedUpsert(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(assignmentRow(BATCH)).thenReturn(Map.of("assignment_id",ASSIGNMENT,"student_id",STUDENT,"status","GRADED"));
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(List.of(STUDENT));
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);

    controller.grade(ASSIGNMENT,STUDENT,new HomeworkController.SubmissionRequest(null,"graded",50d,"review"));

    ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
    ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
    verify(db).update(sql.capture(),args.capture());
    assertEquals(8,sql.getValue().chars().filter(c->c=='?').count());
    assertEquals(8,args.getValue().length);
    assertTrue(sql.getValue().contains("where assignment_submissions.tenant_id=excluded.tenant_id"));
    assertEquals("GRADED",args.getValue()[5]);
    ArgumentCaptor<String> assignmentLookup=ArgumentCaptor.forClass(String.class);
    verify(db,times(2)).queryForMap(assignmentLookup.capture(),any(Object[].class));
    assertTrue(assignmentLookup.getAllValues().get(0).contains("for update"));
    assertTrue(assignmentLookup.getAllValues().get(0).contains("tenant_id=?"));
    ArgumentCaptor<String> eligibility=ArgumentCaptor.forClass(String.class);
    verify(db).queryForList(eligibility.capture(),eq(UUID.class),any(Object[].class));
    assertTrue(eligibility.getValue().contains("join students st"));
    assertTrue(eligibility.getValue().contains("for share of e, st"));
  }

  @Test void rejectsInactiveStudentBeforeGradingWrite(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(assignmentRow(BATCH));
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(List.of());
    assertThrows(IllegalArgumentException.class,()->controller.grade(ASSIGNMENT,STUDENT,new HomeworkController.SubmissionRequest(null,"GRADED",10d,null)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void preventsMovingHomeworkAfterSubmissionsExist() {
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(assignmentRow(BATCH));
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(List.of(BATCH));
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    assertThrows(IllegalArgumentException.class,()->controller.update(ASSIGNMENT,new HomeworkController.HomeworkRequest(OTHER_BATCH,null,"Changed",null,null)));
    verify(db,never()).update(contains("update assignments"),any(Object[].class));
  }

  @Test void preventsDeletingHomeworkWithSubmissionsAndLocksTheAssignment(){
    when(db.queryForMap(contains("for update"),any(Object[].class))).thenReturn(assignmentRow(BATCH));
    when(db.queryForObject(contains("assignment_submissions"),eq(Integer.class),any(Object[].class))).thenReturn(1);
    assertThrows(IllegalArgumentException.class,()->controller.delete(ASSIGNMENT));
    verify(db,never()).update(contains("delete from assignments"),any(Object[].class));
  }

  @Test void deletesHomeworkOnlyWhenNoSubmissionsExist(){
    when(db.queryForMap(contains("for update"),any(Object[].class))).thenReturn(assignmentRow(BATCH));
    when(db.queryForObject(contains("assignment_submissions"),eq(Integer.class),any(Object[].class))).thenReturn(0);
    when(db.update(contains("delete from assignments"),any(Object[].class))).thenReturn(1);
    assertEquals(Boolean.TRUE,controller.delete(ASSIGNMENT).get("deleted"));
    verify(db).update(contains("delete from assignments"),any(Object[].class));
  }

  @Test void deleteAndGradeAreTransactional() throws Exception {
    assertTrue(HomeworkController.class.getMethod("delete",UUID.class).isAnnotationPresent(Transactional.class));
    assertTrue(HomeworkController.class.getMethod("grade",UUID.class,UUID.class,HomeworkController.SubmissionRequest.class).isAnnotationPresent(Transactional.class));
  }

  @Test void updateIsTransactional() throws Exception {
    assertTrue(HomeworkController.class.getMethod("create",HomeworkController.HomeworkRequest.class).isAnnotationPresent(Transactional.class));
    assertTrue(HomeworkController.class.getMethod("update",UUID.class,HomeworkController.HomeworkRequest.class).isAnnotationPresent(Transactional.class));
  }

  @Test void writeEndpointsRequireHomeworkManage() throws Exception {
    for(String name:List.of("create","update","delete","grade")){
      Method method=Arrays.stream(HomeworkController.class.getMethods()).filter(m->m.getName().equals(name)).findFirst().orElseThrow();
      assertTrue(method.getAnnotation(PreAuthorize.class).value().contains("homework.manage"),name);
    }
  }



  @Test void createPublishesOneAssignmentEventPerActiveEnrolledStudent(){
    UUID secondStudent=UUID.fromString("60000000-0000-0000-0000-000000000002");
    LocalDateTime dueAt=LocalDateTime.now().plusDays(2);
    when(db.queryForList(contains("from batches"),eq(UUID.class),any(Object[].class))).thenReturn(List.of(BATCH));
    when(db.queryForList(contains("from enrollments e"),eq(UUID.class),any(Object[].class))).thenReturn(List.of(STUDENT,secondStudent));
    when(db.update(contains("insert into assignments"),any(Object[].class))).thenReturn(1);
    when(db.queryForMap(contains("select id,batch_id"),any(Object[].class))).thenReturn(assignmentRow(BATCH));

    controller.create(new HomeworkController.HomeworkRequest(BATCH,null,"Assigned homework",null,dueAt));

    ArgumentCaptor<Object[]> insertArgs=ArgumentCaptor.forClass(Object[].class);
    verify(db).update(contains("insert into assignments"),insertArgs.capture());
    UUID assignmentId=(UUID)insertArgs.getValue()[0];
    ArgumentCaptor<DomainEvent> published=ArgumentCaptor.forClass(DomainEvent.class);
    verify(events,times(2)).publish(published.capture());
    assertEquals(Set.of(STUDENT,secondStudent),published.getAllValues().stream()
      .map(event->(UUID)((Map<?,?>)event.payload()).get("studentId")).collect(java.util.stream.Collectors.toSet()));
    for(DomainEvent event:published.getAllValues()){
      assertEquals(TENANT,event.tenantId());
      assertEquals("HOMEWORK_ASSIGNMENT",event.aggregateType());
      assertEquals("homework.assignment.assigned",event.eventType());
      assertEquals(assignmentId,event.aggregateId());
      Map<?,?> payload=(Map<?,?>)event.payload();
      assertEquals(assignmentId,payload.get("assignmentId"));
      assertEquals(BATCH,payload.get("batchId"));
      assertEquals(payload.get("studentId").toString(),payload.get("_automationCooldownKey"));
      assertEquals(dueAt.toString(),payload.get("dueAt"));
    }
  }

  @Test void createLocksActiveBatchAndTeacherBeforeCheckingAssignmentAndWriting(){
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      if(sql.contains("from batches"))return List.of(BATCH);
      if(sql.contains("from teachers"))return List.of(UUID.fromString("50000000-0000-0000-0000-000000000003"));
      return List.of();
    });
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(assignmentRow(BATCH));

    controller.create(new HomeworkController.HomeworkRequest(BATCH,UUID.fromString("50000000-0000-0000-0000-000000000003"),"New homework",null,null));

    org.mockito.InOrder order=inOrder(db);
    order.verify(db).queryForList(contains("from batches"),eq(UUID.class),any(Object[].class));
    order.verify(db).queryForList(contains("from teachers"),eq(UUID.class),any(Object[].class));
    order.verify(db).queryForObject(contains("from teacher_batch_assignments"),eq(Integer.class),any(Object[].class));
    order.verify(db).update(contains("insert into assignments"),any(Object[].class));
  }

  @Test void updateLocksActiveBatchAndTeacherBeforeChangingHomework(){
    UUID teacher=UUID.fromString("50000000-0000-0000-0000-000000000003");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(assignmentRow(BATCH)).thenReturn(assignmentRow(BATCH));
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      if(sql.contains("from batches"))return List.of(BATCH);
      if(sql.contains("from teachers"))return List.of(teacher);
      return List.of();
    });
    when(db.queryForObject(contains("from teacher_batch_assignments"),eq(Integer.class),any(Object[].class))).thenReturn(1);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);

    controller.update(ASSIGNMENT,new HomeworkController.HomeworkRequest(BATCH,teacher,"Updated homework",null,null));

    org.mockito.InOrder order=inOrder(db);
    order.verify(db).queryForMap(contains("for update"),any(Object[].class));
    order.verify(db).queryForList(contains("from batches"),eq(UUID.class),any(Object[].class));
    order.verify(db).queryForList(contains("from teachers"),eq(UUID.class),any(Object[].class));
    order.verify(db).queryForObject(contains("from teacher_batch_assignments"),eq(Integer.class),any(Object[].class));
    order.verify(db).update(contains("update assignments"),any(Object[].class));
  }

  @Test void databaseFailureIsNotMisreportedAsMissingHomework(){
    when(db.queryForMap(contains("for update"),any(Object[].class)))
      .thenThrow(new DataAccessResourceFailureException("database unavailable"));
    assertThrows(DataAccessResourceFailureException.class,()->controller.update(
      ASSIGNMENT,new HomeworkController.HomeworkRequest(BATCH,null,"Updated",null,null)));
  }

  private Map<String,Object> assignmentRow(UUID batch){
    Map<String,Object> row=new HashMap<>();row.put("id",ASSIGNMENT);row.put("batch_id",batch);row.put("teacher_id",null);row.put("title","Homework");row.put("description",null);row.put("due_at",null);row.put("created_at",null);return row;
  }
}
