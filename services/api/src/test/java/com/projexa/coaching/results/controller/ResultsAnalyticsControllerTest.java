package com.projexa.coaching.results.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ResultsAnalyticsControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID EXAM=UUID.fromString("83000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;
  private ResultsAnalyticsController controller;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new ResultsAnalyticsController(db,mock(ResourceAccess.class));}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void databaseFailureDuringExamLookupPropagatesInsteadOfBecomingNotFound(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenThrow(new DataAccessResourceFailureException("database unavailable"));
    assertThrows(DataAccessResourceFailureException.class,()->controller.dashboard(EXAM));
  }

  @Test void refusesGenerationWhileAnyAttemptIsInProgress(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("status","LIVE"));
    when(db.queryForObject(contains("status='IN_PROGRESS'"),eq(Integer.class),any(Object[].class))).thenReturn(1);
    assertThrows(IllegalArgumentException.class,()->controller.generate(EXAM));
    verify(db,never()).queryForObject(contains("sum(max_marks)"),eq(Double.class),any(Object[].class));
    verify(db,never()).update(anyString(),any(Object[].class));
  }

  @Test void refusesPublicationWhileAnyAttemptIsInProgress(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("status","LIVE"));
    when(db.queryForObject(contains("status='IN_PROGRESS'"),eq(Integer.class),any(Object[].class))).thenReturn(1);
    assertThrows(IllegalArgumentException.class,()->controller.publish(EXAM));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
}
