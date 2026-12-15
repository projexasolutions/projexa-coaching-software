package com.projexa.coaching.common.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Component
public class JdbcDomainEventPublisher implements DomainEventPublisher {
  private final JdbcTemplate db;
  private final ObjectMapper mapper;

  public JdbcDomainEventPublisher(JdbcTemplate db, ObjectMapper mapper) {
    this.db=db;
    this.mapper=mapper;
  }

  @Override
  @Transactional
  public void publish(DomainEvent event) {
    if(event==null || event.tenantId()==null || event.aggregateType()==null || event.aggregateType().isBlank()
       || event.eventType()==null || event.eventType().isBlank()) {
      throw new IllegalArgumentException("Tenant, aggregate type and event type are required");
    }
    UUID id=event.eventId()==null?UUID.randomUUID():UUID.fromString(event.eventId());
    Object payload=event.payload()==null?Map.of():event.payload();
    final String json;
    try {
      json=mapper.writeValueAsString(payload);
    } catch(JsonProcessingException ex) {
      throw new IllegalArgumentException("Event payload cannot be serialized",ex);
    }
    int inserted=db.update(
      "insert into outbox_events(id,tenant_id,aggregate_type,aggregate_id,event_type,payload) values(?,?,?,?,?,?::jsonb)",
      id,event.tenantId(),event.aggregateType(),event.aggregateId(),event.eventType(),json);
    if(inserted!=1)throw new IllegalStateException("Transactional outbox event was not inserted");
  }
}
