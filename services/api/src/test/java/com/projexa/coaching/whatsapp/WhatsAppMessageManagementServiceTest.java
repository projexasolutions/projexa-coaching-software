package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppMessageManagementServiceTest {
    private static final String LOCK_SQL =
        "select status from whatsapp_messages where tenant_id=? and id=? for update";
    private static final String CANCEL_SQL = """
        update whatsapp_messages
        set status='CANCELLED',last_error='CANCELLED_BY_USER',claimed_at=null,
            claim_token=null,updated_at=now()
        where tenant_id=? and id=? and status in ('PENDING_POLICY','QUEUED','RETRY_WAIT')
        """;

    @Test
    void queuedMessageIsCancelledWithinTenant() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(), message=UUID.randomUUID();
        when(db.queryForObject(LOCK_SQL,String.class,tenant,message)).thenReturn("QUEUED");
        when(db.update(CANCEL_SQL,tenant,message)).thenReturn(1);

        var result=new WhatsAppMessageManagementService(db).cancel(tenant,message);

        assertTrue(result.cancelled());
        assertEquals("CANCELLED",result.status());
        verify(db).update(CANCEL_SQL,tenant,message);
    }

    @Test
    void processingMessageIsNotClaimedAsCancellable() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(), message=UUID.randomUUID();
        when(db.queryForObject(LOCK_SQL,String.class,tenant,message)).thenReturn("PROCESSING");

        var result=new WhatsAppMessageManagementService(db).cancel(tenant,message);

        assertFalse(result.cancelled());
        assertEquals("PROCESSING",result.status());
        assertEquals("PROVIDER_DISPATCH_MAY_ALREADY_BE_IN_FLIGHT",result.reason());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void cancellationIsIdempotentForAlreadyCancelledMessage() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(), message=UUID.randomUUID();
        when(db.queryForObject(LOCK_SQL,String.class,tenant,message)).thenReturn("CANCELLED");

        var result=new WhatsAppMessageManagementService(db).cancel(tenant,message);

        assertTrue(result.cancelled());
        assertEquals("ALREADY_CANCELLED",result.reason());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void wrongTenantOrMissingMessageReturnsNotFoundWithoutWrite() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(), message=UUID.randomUUID();
        when(db.queryForObject(LOCK_SQL,String.class,tenant,message))
            .thenThrow(new EmptyResultDataAccessException(1));

        var result=new WhatsAppMessageManagementService(db).cancel(tenant,message);

        assertFalse(result.cancelled());
        assertEquals("NOT_FOUND",result.status());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void sentMessageCannotBeCancelled() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(), message=UUID.randomUUID();
        when(db.queryForObject(LOCK_SQL,String.class,tenant,message)).thenReturn("SENT");

        var result=new WhatsAppMessageManagementService(db).cancel(tenant,message);

        assertFalse(result.cancelled());
        assertEquals("SENT",result.status());
        assertEquals("MESSAGE_NOT_CANCELLABLE",result.reason());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void historyQueryIsTenantScopedAndDoesNotReturnRecipientPayload() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID();
        when(db.queryForList(anyString(),eq(tenant))).thenReturn(List.of());

        assertTrue(new WhatsAppMessageManagementService(db).list(tenant).isEmpty());

        var captor=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).queryForList(captor.capture(),eq(tenant));
        String sql=captor.getValue().toLowerCase();
        assertTrue(sql.contains("where tenant_id=?"));
        assertFalse(sql.contains("recipient_e164"));
        assertFalse(sql.contains("recipient_ciphertext"));
        assertFalse(sql.contains("parameters_ciphertext"));
    }
}
