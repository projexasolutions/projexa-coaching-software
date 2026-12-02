package com.projexa.coaching.communication.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import java.lang.reflect.Method;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VideoControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID HOST=UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID OTHER=UUID.fromString("10000000-0000-0000-0000-000000000002");
  private static final UUID SESSION=UUID.fromString("20000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;private VideoController controller;private Authentication auth;
  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new VideoController(db);auth=mock(Authentication.class);when(auth.getName()).thenReturn(HOST.toString());}
  @AfterEach void clear(){TenantContextHolder.clear();}
  private Map<String,Object> row(UUID host,String status){return Map.of("host_user_id",host,"status",status);}
  @Test void nonHostCannotManageParticipants(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(row(OTHER,"SCHEDULED"));assertThrows(AccessDeniedException.class,()->controller.participant(SESSION,Map.of("userId",OTHER.toString()),auth));verify(db,never()).update(anyString(),any(Object[].class));}
  @Test void nonHostCannotChangeStatus(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(row(OTHER,"SCHEDULED"));assertThrows(AccessDeniedException.class,()->controller.status(SESSION,Map.of("status","LIVE"),auth));verify(db,never()).update(anyString(),any(Object[].class));}
  @ParameterizedTest
  @ValueSource(strings={"ENDED","CANCELLED"})
  void closedSessionsRejectNewParticipants(String status){
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(row(HOST,status));
    assertThrows(IllegalArgumentException.class,()->controller.participant(SESSION,Map.of("userId",OTHER.toString()),auth));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
  @Test void scheduledSessionCannotSkipDirectlyToEnded(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(row(HOST,"SCHEDULED"));assertThrows(IllegalArgumentException.class,()->controller.status(SESSION,Map.of("status","ENDED"),auth));verify(db,never()).update(anyString(),any(Object[].class));}
  @Test void hostCanStartScheduledSession(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(row(HOST,"SCHEDULED"));when(db.update(anyString(),any(Object[].class))).thenReturn(1);assertEquals(true,controller.status(SESSION,Map.of("status","LIVE"),auth).get("updated"));verify(db).update(contains("update video_sessions set status"),any(Object[].class));}
  @Test void managementMethodsAreTransactional(){for(String name:List.of("create","participant","status")){Method method=Arrays.stream(VideoController.class.getMethods()).filter(m->m.getName().equals(name)).findFirst().orElseThrow();assertTrue(method.isAnnotationPresent(Transactional.class),name+" must be transactional");}}
}
