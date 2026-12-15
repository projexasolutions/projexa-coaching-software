package com.projexa.coaching.common.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JdbcDomainEventPublisherTest {
  @Test
  void insertsTenantScopedEventWithJsonPayload() throws Exception {
    JdbcTemplate db=mock(JdbcTemplate.class);
    ObjectMapper mapper=new ObjectMapper();
    UUID id=UUID.randomUUID(),tenant=UUID.randomUUID(),aggregate=UUID.randomUUID();
    DomainEvent event=new DomainEvent(id.toString(),tenant,"PAYMENT","finance.payment.confirmed",aggregate,Map.of("amount",125.50,"studentId","student"));
    JdbcDomainEventPublisher publisher=new JdbcDomainEventPublisher(db,mapper);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);

    publisher.publish(event);

    String sql="insert into outbox_events(id,tenant_id,aggregate_type,aggregate_id,event_type,payload) values(?,?,?,?,?,?::jsonb)";
    var args=org.mockito.ArgumentCaptor.forClass(Object[].class);
    verify(db).update(eq(sql),args.capture());
    assertEquals(6,args.getValue().length);
    assertEquals(id,args.getValue()[0]);
    assertEquals(tenant,args.getValue()[1]);
    assertEquals("PAYMENT",args.getValue()[2]);
    assertEquals(aggregate,args.getValue()[3]);
    assertEquals("finance.payment.confirmed",args.getValue()[4]);
    JsonNode payload=mapper.readTree(String.valueOf(args.getValue()[5]));
    assertEquals(125.50,payload.get("amount").asDouble());
    assertEquals("student",payload.get("studentId").asText());
  }

  @Test
  void rejectsInvalidEventBeforeDatabaseWrite() {
    JdbcTemplate db=mock(JdbcTemplate.class);
    DomainEvent event=new DomainEvent(UUID.randomUUID().toString(),UUID.randomUUID(),"PAYMENT"," ",UUID.randomUUID(),Map.of());
    assertThrows(IllegalArgumentException.class,()->new JdbcDomainEventPublisher(db,new ObjectMapper()).publish(event));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
}
