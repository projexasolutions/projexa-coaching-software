package com.projexa.coaching.whatsapp;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Atomic per-tenant dispatch capacity reservation. Duplicate reservations are suppressed,
 * and the short-lived reservation ledger is pruned per tenant.
 */
@Service
public class WhatsAppTenantRateLimitService {
    public static final int DEFAULT_LIMIT_PER_MINUTE = 30;
    public static final Duration WINDOW = Duration.ofSeconds(60);
    private static final Duration RESERVATION_RETENTION = Duration.ofMinutes(2);

    public enum Outcome { RESERVED, THROTTLED, DUPLICATE }

    public record Reservation(Outcome outcome, Instant windowStartedAt, Instant retryAt,
                             int reservedCount) {
        public boolean reserved() { return outcome == Outcome.RESERVED; }
    }

    private final JdbcTemplate db;
    private final int limitPerMinute;

    @Autowired
    public WhatsAppTenantRateLimitService(JdbcTemplate db) {
        this(db, DEFAULT_LIMIT_PER_MINUTE);
    }

    /** Limit override is intended for focused integration tests and conservative deployment tuning. */
    public WhatsAppTenantRateLimitService(JdbcTemplate db, int limitPerMinute) {
        if (limitPerMinute < 1 || limitPerMinute > 1000) {
            throw new IllegalArgumentException("WhatsApp tenant rate limit must be between 1 and 1000 per minute.");
        }
        this.db = db;
        this.limitPerMinute = limitPerMinute;
    }

    @Transactional
    public Reservation reserve(UUID tenantId, UUID claimToken) {
        if (tenantId == null || claimToken == null) {
            throw new IllegalArgumentException("Tenant ID and claim token are required.");
        }

        db.update("""
            INSERT INTO whatsapp_dispatch_rate_limits(tenant_id,window_started_at,reserved_count)
            VALUES(?,now(),0) ON CONFLICT(tenant_id) DO NOTHING
            """, tenantId);
        Map<String,Object> window = db.queryForMap("""
            SELECT window_started_at,reserved_count
            FROM whatsapp_dispatch_rate_limits WHERE tenant_id=? FOR UPDATE
            """, tenantId);

        // Claim tokens are UUIDs and only needed for short-lived duplicate suppression.
        db.update("""
            DELETE FROM whatsapp_dispatch_rate_limit_reservations
            WHERE tenant_id=? AND reserved_at < now()-interval '2 minutes'
            """, tenantId);

        Boolean duplicate = db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM whatsapp_dispatch_rate_limit_reservations
                         WHERE tenant_id=? AND claim_token=?)
            """, Boolean.class, tenantId, claimToken);
        if (Boolean.TRUE.equals(duplicate)) {
            return new Reservation(Outcome.DUPLICATE, instant(window.get("window_started_at")),
                null, number(window.get("reserved_count")));
        }

        Instant now = db.queryForObject("SELECT now()", Timestamp.class).toInstant();
        Instant started = instant(window.get("window_started_at"));
        int count = number(window.get("reserved_count"));
        if (!now.isBefore(started.plus(WINDOW))) {
            db.update("""
                UPDATE whatsapp_dispatch_rate_limits
                SET window_started_at=?,reserved_count=0,updated_at=now()
                WHERE tenant_id=?
                """, Timestamp.from(now), tenantId);
            started = now;
            count = 0;
        }

        if (count >= limitPerMinute) {
            return new Reservation(Outcome.THROTTLED, started, started.plus(WINDOW), count);
        }

        db.update("""
            UPDATE whatsapp_dispatch_rate_limits
            SET reserved_count=reserved_count+1,updated_at=now()
            WHERE tenant_id=?
            """, tenantId);
        db.update("""
            INSERT INTO whatsapp_dispatch_rate_limit_reservations
                (tenant_id,claim_token,window_started_at,reserved_at)
            VALUES(?,?,?,now())
            """, tenantId, claimToken, Timestamp.from(started));
        return new Reservation(Outcome.RESERVED, started, null, count + 1);
    }

    private Instant instant(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.toInstant();
        if (value instanceof Instant instant) return instant;
        return Instant.parse(String.valueOf(value));
    }

    private int number(Object value) {
        return value instanceof Number number ? number.intValue() : Integer.parseInt(String.valueOf(value));
    }
}
