package com.projexa.coaching.results.controller;

import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.mockito.ArgumentCaptor;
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
  private DomainEventPublisher events;
  private ResultsAnalyticsController controller;

  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);events=mock(DomainEventPublisher.class);controller=new ResultsAnalyticsController(db,mock(ResourceAccess.class),events);}
  @AfterEach void tearDown(){TenantContextHolder.clear();}

  @Test void databaseFailureDuringExamLookupPropagatesInsteadOfBecomingNotFound(){
    when(db.queryForMap(anyString(),any(Object[].class))).thenThrow(new DataAccessResourceFailureException("database unavailable"));
    assertThrows(DataAccessResourceFailureException.class,()->controller.dashboard(EXAM));
  }


  @Test void publicationEmitsMinimalPerStudentEventsAfterResultAndExamUpdates(){
    UUID resultOne=UUID.fromString("84000000-0000-0000-0000-000000000001");
    UUID resultTwo=UUID.fromString("84000000-0000-0000-0000-000000000002");
    UUID studentOne=UUID.fromString("60000000-0000-0000-0000-000000000001");
    UUID studentTwo=UUID.fromString("60000000-0000-0000-0000-000000000002");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("status","LIVE"));
    when(db.queryForObject(contains("status='IN_PROGRESS'"),eq(Integer.class),any(Object[].class))).thenReturn(0);
    when(db.queryForList(contains("select id,student_id from results"),any(Object[].class))).thenReturn(List.of(
      Map.of("id",resultOne,"student_id",studentOne),Map.of("id",resultTwo,"student_id",studentTwo)));
    when(db.update(contains("update results set status='PUBLISHED'"),any(Object[].class))).thenReturn(2);
    when(db.update(contains("update exams set status='COMPLETED'"),any(Object[].class))).thenReturn(1);

    assertEquals(2,controller.publish(EXAM).get("published"));

    ArgumentCaptor<DomainEvent> captured=ArgumentCaptor.forClass(DomainEvent.class);
    verify(events,times(2)).publish(captured.capture());
    assertEquals(Set.of(resultOne,resultTwo),captured.getAllValues().stream().map(DomainEvent::aggregateId).collect(java.util.stream.Collectors.toSet()));
    for(DomainEvent event:captured.getAllValues()){
      assertEquals(TENANT,event.tenantId());
      assertEquals("EXAM_RESULT",event.aggregateType());
      assertEquals("results.published",event.eventType());
      Map<?,?> payload=(Map<?,?>)event.payload();
      assertEquals(event.aggregateId(),payload.get("resultId"));
      assertEquals(EXAM,payload.get("examId"));
      assertEquals(payload.get("studentId").toString(),payload.get("_automationCooldownKey"));
      assertNotNull(payload.get("publishedAt"));
      assertFalse(payload.containsKey("obtainedMarks"));
    }
    org.mockito.InOrder order=inOrder(db,events);
    order.verify(db).update(contains("update results set status='PUBLISHED'"),any(Object[].class));
    order.verify(db).update(contains("update exams set status='COMPLETED'"),any(Object[].class));
    order.verify(events,times(2)).publish(any(DomainEvent.class));
  }

  @Test void publicationRemainsTransactional() throws Exception{
    assertTrue(java.util.Arrays.stream(ResultsAnalyticsController.class.getMethod("publish",UUID.class).getAnnotations())
      .anyMatch(annotation->annotation.annotationType()==org.springframework.transaction.annotation.Transactional.class));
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
