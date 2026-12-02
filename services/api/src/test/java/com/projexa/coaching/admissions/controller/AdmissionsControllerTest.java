package com.projexa.coaching.admissions.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdmissionsControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LEAD=UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID BATCH=UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID STUDENT=UUID.fromString("30000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;
  private AdmissionsController controller;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new AdmissionsController(db);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void rejectsDirectAdmittedStageAndLostWithoutReasonOnCreate(){
    assertThrows(IllegalArgumentException.class,()->controller.create(new AdmissionsController.Lead("Lead",null,null,null,"ADMITTED",null,null)));
    assertThrows(IllegalArgumentException.class,()->controller.create(new AdmissionsController.Lead("Lead",null,null,null,"LOST",null,null)));
    assertThrows(IllegalArgumentException.class,()->controller.create(new AdmissionsController.Lead("Lead",null,null,null,"LOST",null,"   ")));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void validatesLeadColumnLengthsAndEmailBeforeWrites(){
    assertThrows(IllegalArgumentException.class,()->controller.create(new AdmissionsController.Lead("N".repeat(101),null,null,null,null,null,null)));
    assertThrows(IllegalArgumentException.class,()->controller.create(new AdmissionsController.Lead("Lead","P".repeat(31),null,null,null,null,null)));
    assertThrows(IllegalArgumentException.class,()->controller.create(new AdmissionsController.Lead("Lead",null,"invalid",null,null,null,null)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void normalizesStageFilterBeforeQuery(){
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
    controller.list(" enquiry ",null);
    ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
    verify(db).queryForList(anyString(),args.capture());
    assertEquals("ENQUIRY",args.getValue()[1]);
    assertEquals("ENQUIRY",args.getValue()[2]);
  }

  @Test void rejectsCrossTenantActivityAttribution(){
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
    assertThrows(IllegalArgumentException.class,()->controller.activity(LEAD,new AdmissionsController.Activity(UUID.fromString("90000000-0000-0000-0000-000000000001"),"CALL","notes")));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void updateRejectsWhitespaceOnlyLostReasonBeforeWrite(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("stage","ENQUIRY"));
    assertThrows(IllegalArgumentException.class,()->controller.update(LEAD,
      new AdmissionsController.Lead("Prospect",null,null,null,"LOST",null,"   ")));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void databaseFailureDuringLeadLockIsNotMisreportedAsNotFound(){
    when(db.queryForMap(anyString(),any(Object[].class)))
      .thenThrow(new DataAccessResourceFailureException("database unavailable"));
    assertThrows(DataAccessResourceFailureException.class,()->controller.update(LEAD,
      new AdmissionsController.Lead("Prospect",null,null,null,"COUNSELLING",null,null)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void convertedLeadCannotBeMovedBackToAnotherStage(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("stage","ADMITTED"));
    assertThrows(IllegalArgumentException.class,()->controller.move(LEAD,Map.of("stage","COUNSELLING")));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void conversionRejectsArchivedAcademicYearBeforeStudentWrites(){
    when(db.queryForMap(contains("select * from leads"),any(Object[].class))).thenReturn(leadRow());
    when(db.queryForMap(contains("from batches b"),any(Object[].class))).thenReturn(batchRow("ARCHIVED",true,2));
    assertThrows(IllegalArgumentException.class,()->controller.convert(LEAD,new AdmissionsController.ConvertRequest("ADM-1",BATCH)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void conversionEnforcesBatchCapacityBeforeStudentWrites(){
    when(db.queryForMap(contains("select * from leads"),any(Object[].class))).thenReturn(leadRow());
    when(db.queryForMap(contains("from batches b"),any(Object[].class))).thenReturn(batchRow("ACTIVE",true,1));
    when(db.queryForObject(contains("from enrollments where"),eq(Integer.class),any(Object[].class))).thenReturn(1);
    assertThrows(IllegalArgumentException.class,()->controller.convert(LEAD,new AdmissionsController.ConvertRequest("ADM-1",BATCH)));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void conversionLocksBatchAndCarriesProgramIntoEnrollment(){
    UUID program=UUID.fromString("40000000-0000-0000-0000-000000000001");
    Map<String,Object> batch=batchRow("ACTIVE",true,3);batch.put("program_id",program);
    when(db.queryForMap(contains("select * from leads"),any(Object[].class))).thenReturn(leadRow());
    when(db.queryForMap(contains("from batches b"),any(Object[].class))).thenReturn(batch);
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenAnswer(invocation->{
      String sql=invocation.getArgument(0);
      if(sql.contains("from programs where"))return 1;
      if(sql.contains("from program_subjects"))return 1;
      return 0;
    });
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    Map<String,Object> result=controller.convert(LEAD,new AdmissionsController.ConvertRequest("ADM-1",BATCH));
    assertEquals(LEAD,result.get("leadId"));assertEquals(BATCH,result.get("batchId"));
    ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
    verify(db,times(4)).update(sql.capture(),args.capture());
    verify(db).update(contains("insert into enrollments"),any(Object[].class));
    verify(db).queryForMap(contains("from batches b"),any(Object[].class));
    assertTrue(sql.getAllValues().get(0).contains("insert into students"));
    assertEquals("ADM-1",args.getAllValues().get(0)[2]);
  }

  @Test void writeLifecycleMethodsAreTransactional() throws Exception{
    for(String name:List.of("create","update","move","activity","followUp","convert","complete")){
      Method method=Arrays.stream(AdmissionsController.class.getMethods()).filter(m->m.getName().equals(name)).findFirst().orElseThrow();
      assertTrue(method.isAnnotationPresent(Transactional.class),name+" must be transactional");
    }
  }

  private Map<String,Object> leadRow(){
    Map<String,Object> row=new HashMap<>();row.put("id",LEAD);row.put("stage","ENQUIRY");row.put("name","Prospect");row.put("email",null);row.put("phone",null);return row;
  }
  private Map<String,Object> batchRow(String yearStatus,boolean classActive,int capacity){
    Map<String,Object> row=new HashMap<>();row.put("id",BATCH);row.put("academic_year_id",UUID.fromString("50000000-0000-0000-0000-000000000001"));
    row.put("class_id",UUID.fromString("60000000-0000-0000-0000-000000000001"));row.put("stream_id",null);row.put("program_id",null);
    row.put("capacity",capacity);row.put("status","ACTIVE");row.put("academic_year_status",yearStatus);row.put("class_active",classActive);return row;
  }
}
