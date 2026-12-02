package com.projexa.coaching.portal.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.mockito.ArgumentCaptor;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PortalControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID STUDENT=UUID.fromString("60000000-0000-0000-0000-000000000001");
  private static final UUID ASSIGNMENT=UUID.fromString("70000000-0000-0000-0000-000000000001");
  private static final UUID BATCH=UUID.fromString("50000000-0000-0000-0000-000000000001");
  private JdbcTemplate db; private ResourceAccess access; private PortalController controller;
  private Authentication auth;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);access=mock(ResourceAccess.class);controller=new PortalController(db,access);auth=new UsernamePasswordAuthenticationToken(STUDENT.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));when(access.requireOwnStudent(eq(TENANT),eq(STUDENT),any(Authentication.class))).thenReturn(STUDENT);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void submitLocksAssignmentAndMarksLateWhenDeadlinePassed(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",ASSIGNMENT,"batch_id",BATCH));
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    controller.submitHomework(STUDENT,ASSIGNMENT,auth);
    ArgumentCaptor<String> query=ArgumentCaptor.forClass(String.class);verify(db).queryForMap(query.capture(),any(Object[].class));
    assertTrue(query.getValue().contains("st.status='ACTIVE'"));
    assertTrue(query.getValue().contains("for share of st,e"));
    assertTrue(query.getValue().contains("for update of a"));
    ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
    verify(db).update(sql.capture(),args.capture());
    assertTrue(sql.getValue().contains("due_at<CURRENT_TIMESTAMP"));
    assertTrue(sql.getValue().contains("assignment_submissions.status='PENDING'"));
    assertTrue(sql.getValue().contains("assignment_submissions.tenant_id=excluded.tenant_id"));
    assertEquals(6,args.getValue().length);
  }

  @Test void duplicateSubmissionIsRejectedWhenUpsertDoesNotChangeRow(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",ASSIGNMENT,"batch_id",BATCH));
    when(db.update(anyString(),any(Object[].class))).thenReturn(0);
    assertThrows(IllegalArgumentException.class,()->controller.submitHomework(STUDENT,ASSIGNMENT,auth));
  }
  @Test void missingOrInactiveAssignmentMapsToDomainValidation(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenThrow(new EmptyResultDataAccessException(1));
    assertThrows(IllegalArgumentException.class,()->controller.submitHomework(STUDENT,ASSIGNMENT,auth));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void databaseFailureDuringHomeworkSubmissionPropagates(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenThrow(new DataAccessResourceFailureException("database unavailable"));
    assertThrows(DataAccessResourceFailureException.class,()->controller.submitHomework(STUDENT,ASSIGNMENT,auth));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
}
