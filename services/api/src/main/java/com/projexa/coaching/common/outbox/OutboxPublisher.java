package com.projexa.coaching.common.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.config.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

import java.util.*;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxPublisher {
  private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
  private static final int MAX_ATTEMPTS = 5;
  private static final int PUBLISH_BATCH_SIZE = 10;
  private static final long MIN_CLAIM_LEASE_MARGIN_MILLIS = 1000L;
  private final JdbcTemplate db;
  private final RabbitTemplate rabbit;
  private final ObjectMapper mapper;
  private final long claimLeaseMillis;
  private final long publisherConfirmTimeoutMillis;

  @Autowired
  public OutboxPublisher(JdbcTemplate db, RabbitTemplate rabbit, ObjectMapper mapper,
                        @Value("${outbox.claim-lease-ms:300000}") long claimLeaseMillis,
                        @Value("${outbox.publisher-confirm-timeout-ms:10000}") long publisherConfirmTimeoutMillis) {
    this.db = db;
    this.rabbit = rabbit;
    this.mapper = mapper;
    this.claimLeaseMillis = Math.max(1000L, claimLeaseMillis);
    this.publisherConfirmTimeoutMillis = Math.max(1L, publisherConfirmTimeoutMillis);
    if (this.claimLeaseMillis - this.publisherConfirmTimeoutMillis < MIN_CLAIM_LEASE_MARGIN_MILLIS) {
      throw new IllegalArgumentException("outbox claim lease must exceed publisher confirm timeout by at least "
          + MIN_CLAIM_LEASE_MARGIN_MILLIS + " ms");
    }
  }

  public OutboxPublisher(JdbcTemplate db, RabbitTemplate rabbit, ObjectMapper mapper, long claimLeaseMillis) {
    this(db, rabbit, mapper, claimLeaseMillis, 10000L);
  }

  @Scheduled(fixedDelayString="${outbox.poll-ms:2000}")
  public void publishPending() {
    recoverStaleClaims();
    List<Map<String,Object>> events = db.queryForList(
      "select id,tenant_id,aggregate_type,aggregate_id,event_type,payload from outbox_events " +
      "where status='PENDING' and available_at<=now() and attempts<5 order by created_at limit " + PUBLISH_BATCH_SIZE);

    for (Map<String,Object> e : events) {
      UUID id = (UUID)e.get("id");
      UUID claimToken = UUID.randomUUID();
      int claimed = db.update(
        "update outbox_events set status='PUBLISHING',claim_token=?,attempts=attempts+1,claimed_at=now(),last_error=null,updated_at=now() " +
        "where id=? and status='PENDING' and attempts<5", claimToken, id);
      if (claimed != 1) continue;

      try {
        Map<String,Object> message = new LinkedHashMap<>();
        message.put("id", id.toString());
        message.put("tenantId", e.get("tenant_id"));
        message.put("aggregateType", e.get("aggregate_type"));
        message.put("aggregateId", e.get("aggregate_id"));
        message.put("eventType", e.get("event_type"));
        Object payload = e.get("payload");
        if (payload instanceof Map<?,?>) {
          message.put("payload", payload);
        } else {
          message.put("payload", mapper.readValue(String.valueOf(payload), Object.class));
        }

        CorrelationData correlation = new CorrelationData(id.toString());
        rabbit.convertAndSend(RabbitConfig.EXCHANGE, String.valueOf(e.get("event_type")), message, correlation);
        CorrelationData.Confirm confirm = correlation.getFuture().get(publisherConfirmTimeoutMillis, TimeUnit.MILLISECONDS);
        if (!confirm.isAck()) throw new IllegalStateException("RabbitMQ publisher confirm was negative");
        if (correlation.getReturned() != null) throw new IllegalStateException("RabbitMQ returned the event as unroutable");
        db.update("update outbox_events set status='PUBLISHED',published_at=now(),claimed_at=null,claim_token=null,last_error=null,updated_at=now() " +
                 "where id=? and status='PUBLISHING' and claim_token=?", id, claimToken);
      } catch (Exception ex) {
        String errorType = ex.getClass().getSimpleName();
        if (ex instanceof java.util.concurrent.TimeoutException) {
          // The broker may have accepted the publish even though its confirm was delayed.
          // Keep the claim until lease recovery rather than immediately making the event
          // available to another publisher and creating an avoidable concurrent duplicate.
          log.warn("Outbox event {} publisher confirmation timed out; retaining claim until lease recovery", id);
          continue;
        }
        try {
          db.update(
            "update outbox_events set status=case when attempts>=5 then 'FAILED' else 'PENDING' end," +
            "available_at=case when attempts>=5 then now() else now()+(LEAST(300,30*power(2,attempts-1))*interval '1 second') end," +
            "claimed_at=null,claim_token=null,last_error=left(?,1000),updated_at=now() where id=? and status='PUBLISHING' and claim_token=?",
            errorType, id, claimToken);
        } catch (Exception updateFailure) {
          log.error("Could not persist outbox failure state for event {} ({}); claim lease will recover it", id, errorType);
        }
        log.warn("Outbox event {} publish failed ({})", id, errorType);
      }
    }
  }

  private void recoverStaleClaims() {
    db.update(
      "update outbox_events set status=case when attempts>=5 then 'FAILED' else 'PENDING' end," +
      "available_at=case when attempts>=5 then available_at else now() end," +
      "claimed_at=null,claim_token=null,last_error=case when attempts>=5 then 'Claim lease expired at retry limit' else 'Claim lease expired; retry scheduled' end," +
      "updated_at=now() where status='PUBLISHING' and (claimed_at is null or claimed_at < now()-(? * interval '1 millisecond'))",
      claimLeaseMillis);
  }
}
