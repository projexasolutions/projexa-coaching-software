package com.projexa.coaching.timetable.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.time.LocalTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TimetableControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID BATCH=UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID SUBJECT=UUID.fromString("40000000-0000-0000-0000-000000000001");
  private static final UUID TEACHER=UUID.fromString("50000000-0000-0000-0000-000000000001");
  private static final UUID ROOM=UUID.fromString("60000000-0000-0000-0000-000000000001");
  private static final UUID ENTRY=UUID.fromString("70000000-0000-0000-0000-000000000001");
  private static final String RESOURCE_LOCK_SQL="select pg_advisory_xact_lock(hashtext(?),hashtext(?))";
  private JdbcTemplate db;
  private TimetableController controller;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new TimetableController(db);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void rejectsSubjectNotMappedToBatchClassAndAcademicYear(){
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(validBatchRows());
    when(db.queryForObject(eq("select count(*) from subjects where id=? and tenant_id=? and active=true"),eq(Integer.class),eq(SUBJECT),eq(TENANT))).thenReturn(1);
    when(db.queryForObject(contains("join class_subjects cs"),eq(Integer.class),eq(SUBJECT),eq(BATCH),eq(TENANT))).thenReturn(0);
    assertThrows(IllegalArgumentException.class,()->controller.create(request(SUBJECT,null,null)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void rejectsTeacherNotAssignedToActiveBatch(){
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(validBatchRows());
    when(db.queryForObject(contains("teacher_batch_assignments tba"),eq(Integer.class),any(Object[].class))).thenReturn(0);
    assertThrows(IllegalArgumentException.class,()->controller.create(request(null,TEACHER,null)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void rejectsBatchWithInactiveAcademicResources(){
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
    assertThrows(IllegalArgumentException.class,()->controller.create(request(null,null,ROOM)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void serializesConflictChecksForBatchTeacherAndClassroom(){
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(validBatchRows());
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      return sql.contains("teacher_batch_assignments tba")||sql.contains("classrooms where id=?")?1:0;
    });
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",ENTRY));

    controller.create(request(null,TEACHER,ROOM));

    var args=org.mockito.ArgumentCaptor.forClass(Object[].class);
    verify(db,times(3)).query(eq(RESOURCE_LOCK_SQL),any(RowCallbackHandler.class),args.capture());
    List<String> keys=args.getAllValues().stream().map(a->(String)a[1]).toList();
    assertEquals(List.of("BATCH:"+BATCH,"CLASSROOM:"+ROOM,"TEACHER:"+TEACHER),keys);
  }

  @Test void deleteUsesSingleTenantScopedStatementAndReportsConcurrentRemoval(){
    when(db.update(contains("delete from timetable_entries where id=? and tenant_id=?"),eq(ENTRY),eq(TENANT))).thenReturn(0);
    assertThrows(IllegalArgumentException.class,()->controller.delete(ENTRY));
    verify(db).update(contains("delete from timetable_entries where id=? and tenant_id=?"),eq(ENTRY),eq(TENANT));
    verify(db,never()).queryForObject(anyString(),eq(Integer.class),any(Object[].class));
  }

  @Test void deleteReturnsSuccessOnlyWhenOneTenantRowWasDeleted(){
    when(db.update(contains("delete from timetable_entries where id=? and tenant_id=?"),eq(ENTRY),eq(TENANT))).thenReturn(1);
    assertEquals(Boolean.TRUE,controller.delete(ENTRY).get("deleted"));
    verify(db).update(contains("delete from timetable_entries where id=? and tenant_id=?"),eq(ENTRY),eq(TENANT));
  }

  private TimetableController.EntryRequest request(UUID subject,UUID teacher,UUID classroom){
    return new TimetableController.EntryRequest(BATCH,subject,teacher,classroom,1,LocalTime.of(9,0),LocalTime.of(10,0));
  }
  private List<Map<String,Object>> validBatchRows(){
    Map<String,Object> row=new HashMap<>();
    row.put("id",BATCH);row.put("academic_year_id",UUID.fromString("10000000-0000-0000-0000-000000000001"));
    row.put("class_id",UUID.fromString("30000000-0000-0000-0000-000000000001"));row.put("stream_id",null);
    return List.of(row);
  }
}
