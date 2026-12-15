package com.projexa.coaching.reports.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportsControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;
  private ReportsController controller;
  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new ReportsController(db);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void attendanceReportIsTenantScopedUsesClosedSessionsAndCountsLateAsAttendance(){
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
    assertEquals(List.of(),controller.attendance());
    var sql=org.mockito.ArgumentCaptor.forClass(String.class);
    var args=org.mockito.ArgumentCaptor.forClass(Object[].class);
    verify(db).queryForList(sql.capture(),args.capture());
    assertArrayEquals(new Object[]{TENANT},args.getValue());
    String query=sql.getValue();
    assertTrue(query.contains("where s.tenant_id=?"));
    assertTrue(query.contains("closed_session.status='CLOSED'"));
    assertTrue(query.contains("ar.status in ('PRESENT','ABSENT','LATE','LEAVE')"));
    assertTrue(query.contains("ar.status in ('PRESENT','LATE')"));
    assertTrue(query.contains("count(ar.id) filter"));
  }

  @Test void reportsEndpointsKeepTheirPermissionContracts() throws Exception {
    assertEquals("hasAnyAuthority('reports.read','dashboard.read')",
      ReportsController.class.getMethod("dashboard").getAnnotation(PreAuthorize.class).value());
    assertEquals("hasAuthority('reports.read')",
      ReportsController.class.getMethod("attendance").getAnnotation(PreAuthorize.class).value());
  }
}
