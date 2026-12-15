package com.projexa.coaching.support.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SupportControllerTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), ticketId = UUID.randomUUID();
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final SupportController controller = new SupportController(db);
    @AfterEach void clearTenant() { TenantContextHolder.clear(); }
    private Authentication auth(String authority) {
        Authentication a = mock(Authentication.class);
        when(a.getName()).thenReturn(user.toString());
        doReturn(List.of(new SimpleGrantedAuthority(authority))).when(a).getAuthorities();
        return a;
    }

    @Test void regularUserListIsScopedToCreatorAndTenant() {
        TenantContextHolder.set(tenant);
        Authentication a=auth("dashboard.read");
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
        controller.list(a);
        org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<Object[]> args=org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).queryForList(sql.capture(),args.capture());
        assertTrue(sql.getValue().contains("tenant_id=? and created_by=?"));
        assertArrayEquals(new Object[]{tenant,user},args.getValue());
    }

    @Test void supportManagerListIncludesAllTenantTickets() {
        TenantContextHolder.set(tenant);
        Authentication a=auth("support.manage");
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
        controller.list(a);
        org.mockito.ArgumentCaptor<String> sql=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).queryForList(sql.capture(),any(Object[].class));
        assertTrue(sql.getValue().contains("where tenant_id=?"));
        assertFalse(sql.getValue().contains("created_by=?"));
    }

    @Test void createTrimsFieldsAndNormalizesPriority() {
        TenantContextHolder.set(tenant);
        Authentication a=auth("dashboard.read");
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        Map<String,Object> result=controller.create(new SupportController.Ticket("  Subject  ","  Description  "," high "),a);
        assertNotNull(result.get("id"));
        org.mockito.ArgumentCaptor<Object[]> args=org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(anyString(),args.capture());
        assertEquals("Subject",args.getValue()[3]);
        assertEquals("Description",args.getValue()[4]);
        assertEquals("HIGH",args.getValue()[5]);
        assertEquals("OPEN",args.getValue()[6]);
    }

    @Test void oversizedOrBlankFieldsAreRejectedBeforeWrite() {
        TenantContextHolder.set(tenant);
        Authentication a=auth("dashboard.read");
        assertThrows(ResponseStatusException.class,()->controller.create(new SupportController.Ticket(" ","body","NORMAL"),a));
        assertThrows(ResponseStatusException.class,()->controller.create(new SupportController.Ticket("ok"," ".repeat(5001),"NORMAL"),a));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test void invalidPriorityIsRejectedBeforeWrite() {
        TenantContextHolder.set(tenant);
        Authentication a=auth("dashboard.read");
        assertThrows(ResponseStatusException.class,()->controller.create(new SupportController.Ticket("Subject","Description","CRITICAL"),a));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test void unsupportedStatusIsRejectedBeforeDatabaseRead() {
        TenantContextHolder.set(tenant);
        assertThrows(ResponseStatusException.class,()->controller.status(ticketId,Map.of("status","DELETE")));
        verify(db,never()).queryForObject(anyString(),eq(String.class),any(Object[].class));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test void lockedTicketAllowsValidTransition() {
        TenantContextHolder.set(tenant);
        when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("OPEN");
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        assertEquals("IN_PROGRESS",controller.status(ticketId,Map.of("status","in_progress")).get("status"));
        verify(db).update(anyString(),any(Object[].class));
    }

    @Test void closedTicketCannotBeReopenedThroughStatusEndpoint() {
        TenantContextHolder.set(tenant);
        when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("CLOSED");
        assertThrows(ResponseStatusException.class,()->controller.status(ticketId,Map.of("status","OPEN")));
        verify(db,never()).update(anyString(),any(Object[].class));
    }
}
