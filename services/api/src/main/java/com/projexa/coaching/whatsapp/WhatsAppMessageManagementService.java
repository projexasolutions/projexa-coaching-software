package com.projexa.coaching.whatsapp;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WhatsAppMessageManagementService {
    private static final String LIST_SQL = """
        select id,template_name,template_language,status,provider_message_id,last_error,
               provider_delivery_status,provider_delivery_status_at,
               next_attempt_at,created_at,updated_at
        from whatsapp_messages
        where tenant_id=?
        order by created_at desc
        limit 100
        """;
    private static final String LOCK_SQL =
        "select status from whatsapp_messages where tenant_id=? and id=? for update";
    private static final String CANCEL_SQL = """
        update whatsapp_messages
        set status='CANCELLED',last_error='CANCELLED_BY_USER',claimed_at=null,
            claim_token=null,updated_at=now()
        where tenant_id=? and id=? and status in ('PENDING_POLICY','QUEUED','RETRY_WAIT')
        """;

    private final JdbcTemplate db;

    public WhatsAppMessageManagementService(JdbcTemplate db) {
        this.db = db;
    }

    public record CancelResult(boolean cancelled, String status, String reason) {}

    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(UUID tenantId) {
        if (tenantId == null) throw new IllegalArgumentException("Tenant is required.");
        return db.queryForList(LIST_SQL, tenantId);
    }

    @Transactional
    public CancelResult cancel(UUID tenantId, UUID messageId) {
        if (tenantId == null || messageId == null) {
            throw new IllegalArgumentException("Tenant and message ID are required.");
        }
        String status;
        try {
            status = db.queryForObject(LOCK_SQL, String.class, tenantId, messageId);
        } catch (EmptyResultDataAccessException missingOrWrongTenant) {
            return new CancelResult(false, "NOT_FOUND", "MESSAGE_NOT_FOUND");
        }
        if ("CANCELLED".equals(status)) {
            return new CancelResult(true, status, "ALREADY_CANCELLED");
        }
        if ("PROCESSING".equals(status)) {
            return new CancelResult(false, status, "PROVIDER_DISPATCH_MAY_ALREADY_BE_IN_FLIGHT");
        }
        if (!List.of("PENDING_POLICY","QUEUED","RETRY_WAIT").contains(status)) {
            return new CancelResult(false, status, "MESSAGE_NOT_CANCELLABLE");
        }
        int changed = db.update(CANCEL_SQL, tenantId, messageId);
        if (changed == 1) return new CancelResult(true, "CANCELLED", "CANCELLED_BY_USER");
        return new CancelResult(false, status, "MESSAGE_STATE_CHANGED");
    }
}
