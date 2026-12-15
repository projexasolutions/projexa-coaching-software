package com.projexa.coaching.examinations.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExamManagementControllerTest {
  private JdbcTemplate db;
  private ExamManagementController controller;
  @BeforeEach void setUp(){TenantContextHolder.set(UUID.randomUUID());db=mock(JdbcTemplate.class);controller=new ExamManagementController(db);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}
  @Test void databaseFailureDuringExamLookupPropagates(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenThrow(new DataAccessResourceFailureException("database unavailable"));
    assertThrows(DataAccessResourceFailureException.class,()->controller.get(UUID.randomUUID()));
  }
  @Test void missingExamStillMapsToDomainNotFound(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenThrow(new EmptyResultDataAccessException(1));
    assertThrows(IllegalArgumentException.class,()->controller.get(UUID.randomUUID()));
  }
}
