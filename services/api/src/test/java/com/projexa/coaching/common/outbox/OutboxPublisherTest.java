package com.projexa.coaching.common.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.config.RabbitConfig;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OutboxPublisherTest {
  @Test
  void recoversExpiredAndLegacyNullClaimsBeforePolling() {
    JdbcTemplate db = mock(JdbcTemplate.class);
    RabbitTemplate rabbit = mock(RabbitTemplate.class);
    when(db.queryForList(anyString())).thenReturn(List.of());
    when(db.update(anyString(), any(Object.class))).thenReturn(0);

    new OutboxPublisher(db, rabbit, new ObjectMapper(), 300000L).publishPending();

    var sql = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(db).update(sql.capture(), eq(300000L));
    assertTrue(sql.getValue().contains("status='PUBLISHING'"));
    assertTrue(sql.getValue().contains("claimed_at <"));
    assertTrue(sql.getValue().contains("claimed_at is null"));
    assertTrue(sql.getValue().contains("attempts>=5"));
  }

  @Test
  void sendsClaimedEventAndMarksItPublished() {
    JdbcTemplate db = mock(JdbcTemplate.class);
    RabbitTemplate rabbit = mock(RabbitTemplate.class);
    UUID id = UUID.randomUUID();
    Map<String,Object> event = new HashMap<>();
    event.put("id", id);
    event.put("tenant_id", UUID.randomUUID());
    event.put("aggregate_type", "STUDENT");
    event.put("aggregate_id", UUID.randomUUID());
    event.put("event_type", "student.created");
    event.put("payload", Map.of("name", "Student"));
    when(db.queryForList(anyString())).thenReturn(List.of(event));
    when(db.update(anyString(), any(Object.class))).thenReturn(0, 1, 1);
    doAnswer(invocation -> {
      CorrelationData correlation = invocation.getArgument(3);
      correlation.getFuture().complete(new CorrelationData.Confirm(true, "ack"));
      return null;
    }).when(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq("student.created"), any(Object.class), any(CorrelationData.class));

    new OutboxPublisher(db, rabbit, new ObjectMapper(), 300000L).publishPending();

    verify(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq("student.created"), any(Object.class), any(CorrelationData.class));
    var sql = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(db, times(3)).update(sql.capture(), any(Object.class));
    assertTrue(sql.getAllValues().get(1).contains("claimed_at=now()"));
    assertTrue(sql.getAllValues().get(2).contains("status='PUBLISHED'"));
  }

  @Test
  void providerPublishFailureSchedulesBoundedRetryAndClearsClaim() {
    JdbcTemplate db = mock(JdbcTemplate.class);
    RabbitTemplate rabbit = mock(RabbitTemplate.class);
    UUID id = UUID.randomUUID();
    Map<String,Object> event = new HashMap<>();
    event.put("id", id);
    event.put("tenant_id", UUID.randomUUID());
    event.put("aggregate_type", "STUDENT");
    event.put("aggregate_id", UUID.randomUUID());
    event.put("event_type", "student.created");
    event.put("payload", Map.of("name", "Student"));
    when(db.queryForList(anyString())).thenReturn(List.of(event));
    when(db.update(anyString(), any(Object.class))).thenReturn(0, 1);
    doAnswer(invocation -> {
      CorrelationData correlation = invocation.getArgument(3);
      correlation.getFuture().complete(new CorrelationData.Confirm(false, "nack"));
      return null;
    }).when(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq("student.created"), any(Object.class), any(CorrelationData.class));

    new OutboxPublisher(db, rabbit, new ObjectMapper(), 300000L).publishPending();

    var sql = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(db).update(sql.capture(), anyString(), eq(id));
    assertTrue(sql.getValue().contains("power(2"));
    assertTrue(sql.getValue().contains("attempts>=5"));
    assertTrue(sql.getValue().contains("claimed_at=null"));
    assertTrue(sql.getValue().contains("last_error"));
  }
}

  @Test
  void brokerNegativeConfirmSchedulesRetryInsteadOfMarkingPublished() {
    JdbcTemplate db = mock(JdbcTemplate.class);
    RabbitTemplate rabbit = mock(RabbitTemplate.class);
    UUID id = UUID.randomUUID();
    Map<String,Object> event = new HashMap<>();
    event.put("id", id);
    event.put("tenant_id", UUID.randomUUID());
    event.put("aggregate_type", "STUDENT");
    event.put("aggregate_id", UUID.randomUUID());
    event.put("event_type", "student.created");
    event.put("payload", Map.of("name", "Student"));
    when(db.queryForList(anyString())).thenReturn(List.of(event));
    when(db.update(anyString(), any(Object.class))).thenReturn(0, 1);
    doAnswer(invocation -> {
      CorrelationData correlation = invocation.getArgument(3);
      correlation.getFuture().complete(new CorrelationData.Confirm(false, "nack"));
      return null;
    }).when(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq("student.created"), any(Object.class), any(CorrelationData.class));

    new OutboxPublisher(db, rabbit, new ObjectMapper(), 300000L).publishPending();

    var sql = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(db).update(sql.capture(), anyString(), eq(id));
    assertTrue(sql.getValue().contains("power(2"));
    assertTrue(sql.getValue().contains("claimed_at=null"));
    assertTrue(sql.getValue().contains("status=case when attempts>=5 then 'FAILED' else 'PENDING' end"));
  }

  @Test
  void publisherConfirmTimeoutIsBoundedAndSchedulesRetry() {
    JdbcTemplate db = mock(JdbcTemplate.class);
    RabbitTemplate rabbit = mock(RabbitTemplate.class);
    UUID id = UUID.randomUUID();
    Map<String,Object> event = new HashMap<>();
    event.put("id", id);
    event.put("tenant_id", UUID.randomUUID());
    event.put("aggregate_type", "STUDENT");
    event.put("aggregate_id", UUID.randomUUID());
    event.put("event_type", "student.created");
    event.put("payload", Map.of("name", "Student"));
    when(db.queryForList(anyString())).thenReturn(List.of(event));
    when(db.update(anyString(), any(Object.class))).thenReturn(0, 1);
    new OutboxPublisher(db, rabbit, new ObjectMapper(), 300000L, 1L).publishPending();

    var sql = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(db).update(sql.capture(), anyString(), eq(id));
    assertTrue(sql.getValue().contains("power(2"));
    assertTrue(sql.getValue().contains("claimed_at=null"));
  }
