package com.projexa.coaching.teachers.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.mockito.ArgumentCaptor;

import java.util.*;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FacultyControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID TEACHER=UUID.fromString("50000000-0000-0000-0000-000000000001");
  private static final UUID SUBJECT=UUID.fromString("40000000-0000-0000-0000-000000000001");
  private static final UUID BATCH=UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID ROOM=UUID.fromString("60000000-0000-0000-0000-000000000001");
  private static final String LOCK_SQL="select pg_advisory_xact_lock(hashtext(?),hashtext(?))";
  private JdbcTemplate db;
  private FacultyController controller;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new FacultyController(db);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void trimsEmployeeCodeAndUsesLocaleIndependentStatusNormalization(){
    Locale original=Locale.getDefault();
    try{
      Locale.setDefault(Locale.forLanguageTag("tr-TR"));
      String duplicateSql="select count(*) from teachers where tenant_id=? and lower(trim(employee_code))=lower(?)";
      when(db.queryForObject(eq(duplicateSql),eq(Integer.class),any(Object[].class))).thenReturn(0);
      when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",TEACHER));
      controller.createTeacher(new FacultyController.TeacherRequest(null," Code-7 ","Narayan",null,null,null,"active"));
      ArgumentCaptor<Object[]> insertArgs=ArgumentCaptor.forClass(Object[].class);
      verify(db).update(eq("insert into teachers(id,tenant_id,user_id,employee_code,first_name,last_name,email,phone,status) values(?,?,?,?,?,?,?,?,?)"),insertArgs.capture());
      assertEquals("Code-7",insertArgs.getValue()[3]);
      assertEquals("ACTIVE",insertArgs.getValue()[8]);
      ArgumentCaptor<Object[]> lockArgs=ArgumentCaptor.forClass(Object[].class);
      verify(db).query(eq(LOCK_SQL),any(RowCallbackHandler.class),lockArgs.capture());
      assertEquals(TENANT.toString(),lockArgs.getValue()[0]);
      assertEquals("TEACHER_EMPLOYEE_CODE:code-7",lockArgs.getValue()[1]);
    }finally{Locale.setDefault(original);}
  }

  @Test void classroomReadAllowsFacultyReadersWithoutGrantingWriteAccess(){
    try {
      PreAuthorize annotation=FacultyController.class.getMethod("classrooms").getAnnotation(PreAuthorize.class);
      assertNotNull(annotation);
      assertTrue(annotation.value().contains("teachers.read"));
      assertTrue(annotation.value().contains("academics.read"));
      assertTrue(annotation.value().contains("dashboard.read"));
    } catch (NoSuchMethodException e) { throw new AssertionError(e); }
  }

  @Test void rejectsInactiveBatchBeforeReplacingAssignments(){
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      return sql.contains("from batches")?List.of():List.of(TEACHER);
    });
    assertThrows(IllegalArgumentException.class,()->controller.saveAssignments(TEACHER,new FacultyController.AssignmentRequest(List.of(BATCH),List.of())));
    verify(db,never()).update(contains("delete from teacher_batch_assignments"),any(Object[].class));
    verify(db,never()).update(contains("delete from teacher_subjects"),any(Object[].class));
  }

  @Test void rejectsInactiveTeacherBeforeReplacingAssignments(){
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      return sql.contains("from teachers")?List.of():List.of(BATCH);
    });
    assertThrows(IllegalArgumentException.class,()->controller.saveAssignments(TEACHER,new FacultyController.AssignmentRequest(List.of(),List.of())));
    verify(db,never()).update(contains("delete from teacher_batch_assignments"),any(Object[].class));
    verify(db,never()).update(contains("delete from teacher_subjects"),any(Object[].class));
  }

  @Test void locksActiveAssignmentResourcesBeforeTheTeacherRow(){
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      if(sql.contains("from batches"))return List.of(BATCH);
      if(sql.contains("from subjects"))return List.of(SUBJECT);
      if(sql.contains("from teachers"))return List.of(TEACHER);
      return List.of();
    });
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);

    controller.saveAssignments(TEACHER,new FacultyController.AssignmentRequest(List.of(BATCH),List.of(SUBJECT)));

    org.mockito.InOrder order=inOrder(db);
    order.verify(db).queryForList(contains("from batches"),eq(UUID.class),any(Object[].class));
    order.verify(db).queryForList(contains("from subjects"),eq(UUID.class),any(Object[].class));
    order.verify(db).queryForList(contains("from teachers"),eq(UUID.class),any(Object[].class));
    verify(db).update(contains("delete from teacher_batch_assignments"),any(Object[].class));
  }

  @Test void validatesTeacherFieldLengthsBeforeDatabaseWrites(){
    String tooLong="N".repeat(101);
    assertThrows(IllegalArgumentException.class,()->controller.createTeacher(new FacultyController.TeacherRequest(null,null,tooLong,null,null,null,"ACTIVE")));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void trimsClassroomNameAndLocksNormalizedKey(){
    String duplicateSql="select count(*) from classrooms where tenant_id=? and lower(trim(name))=lower(?)";
    when(db.queryForObject(eq(duplicateSql),eq(Integer.class),any(Object[].class))).thenReturn(0);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",ROOM));
    controller.createClassroom(new FacultyController.ClassroomRequest(" Room A "," R-1 ",25,true));
    ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
    verify(db).update(eq("insert into classrooms(id,tenant_id,name,room_code,capacity,active) values(?,?,?,?,?,true)"),args.capture());
    assertEquals("Room A",args.getValue()[2]);
    assertEquals("R-1",args.getValue()[3]);
    ArgumentCaptor<Object[]> lockArgs=ArgumentCaptor.forClass(Object[].class);
    verify(db).query(eq(LOCK_SQL),any(RowCallbackHandler.class),lockArgs.capture());
    assertEquals("CLASSROOM_NAME:room a",lockArgs.getValue()[1]);
  }

  @Test void serializesConcurrentAssignmentReplacementForOneTeacher(){
    when(db.queryForList(anyString(),eq(UUID.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      if(sql.contains("from batches"))return List.of(BATCH);
      if(sql.contains("from teachers"))return List.of(TEACHER);
      return List.of();
    });
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    controller.saveAssignments(TEACHER,new FacultyController.AssignmentRequest(List.of(BATCH),List.of()));
    ArgumentCaptor<Object[]> lockArgs=ArgumentCaptor.forClass(Object[].class);
    verify(db).query(eq(LOCK_SQL),any(RowCallbackHandler.class),lockArgs.capture());
    assertEquals("TEACHER_ASSIGNMENTS:"+TEACHER.toString().toLowerCase(Locale.ROOT),lockArgs.getValue()[1]);
  }

  @Test void assignmentReplacementAndUniqueNameWritesAreTransactional() throws Exception {
    assertTransactional("saveAssignments",UUID.class,FacultyController.AssignmentRequest.class);
    assertTransactional("createTeacher",FacultyController.TeacherRequest.class);
    assertTransactional("updateTeacher",UUID.class,FacultyController.TeacherRequest.class);
    assertTransactional("createClassroom",FacultyController.ClassroomRequest.class);
    assertTransactional("updateClassroom",UUID.class,FacultyController.ClassroomRequest.class);
  }

  private void assertTransactional(String methodName,Class<?>...parameterTypes)throws Exception{
    Method method=FacultyController.class.getMethod(methodName,parameterTypes);
    assertTrue(method.isAnnotationPresent(Transactional.class),methodName+" must run in a transaction");
  }
}
