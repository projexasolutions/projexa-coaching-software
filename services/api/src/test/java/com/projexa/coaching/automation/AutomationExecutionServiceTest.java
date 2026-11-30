package com.projexa.coaching.automation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.service.AutomationEngine;
import com.projexa.coaching.automation.service.AutomationExecutionService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class AutomationExecutionServiceTest {
    private static final String RULES_SQL = "select id,name,cooldown_seconds,max_depth from automation_rules where tenant_id=? and active=true and trigger_event=?";
    private static final String COOLDOWN_SQL = "select coalesce(cooldown_seconds,0) from automation_rules where tenant_id=? and id=?";
    private static final String SUCCESS_COUNT_SQL = "select count(*) from automation_runs where tenant_id=? and rule_id=? and status='SUCCESS' and started_at>?";
    private static final String CONDITIONS_SQL = "select field_name,operator,comparison_value from automation_conditions where rule_id=? order by group_no";
    private static final String DUPLICATE_SQL = "select count(*) from automation_runs where tenant_id=? and rule_id=? and event_id=?";
    private static final String ACTIONS_SQL = "select action_type,action_config from automation_actions where rule_id=? order by action_order";

    @Test
    void numericConditionUsesSharedEvaluatorAndExecutesMatchingRule() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        String eventId = "evt-100";
        Map<String,Object> rule = new HashMap<>();
        rule.put("id", ruleId); rule.put("max_depth", 3); rule.put("cooldown_seconds", 300);
        when(db.queryForList(eq(RULES_SQL), eq(tenant), eq("numeric.trigger"))).thenReturn(List.of(rule));
        when(db.queryForObject(eq(COOLDOWN_SQL), eq(Integer.class), eq(tenant), eq(ruleId))).thenReturn(300);
        when(db.queryForObject(eq(SUCCESS_COUNT_SQL), eq(Integer.class), eq(tenant), eq(ruleId), any())).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL), eq(ruleId))).thenReturn(List.of(Map.of(
                "field_name", "amount", "operator", "GREATER_THAN", "comparison_value", "20")));
        when(db.queryForObject(eq(DUPLICATE_SQL), eq(Integer.class), eq(tenant), eq(ruleId), eq(eventId))).thenReturn(0);
        when(db.queryForList(eq(ACTIONS_SQL), eq(ruleId))).thenReturn(List.of());

        AutomationExecutionService service = new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
        service.executeEvent(tenant, "numeric.trigger", eventId, Map.of("amount", "100", "_automationDepth", 0));

        verify(db).queryForObject(eq(SUCCESS_COUNT_SQL), eq(Integer.class), eq(tenant), eq(ruleId), any());
        verify(db).update(eq("insert into automation_runs(id,tenant_id,rule_id,event_id,status,attempt_count,started_at) values(?,?,?,?,?,?,now())"),
                any(UUID.class), eq(tenant), eq(ruleId), eq(eventId), eq("RUNNING"), eq(1));
        verify(db).update(eq("update automation_runs set status='SUCCESS',completed_at=now() where id=?"), any(UUID.class));
    }

    @Test
    void malformedAutomationDepthFailsClosed() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        Map<String,Object> rule = new HashMap<>();
        rule.put("id", ruleId); rule.put("max_depth", 3); rule.put("cooldown_seconds", 0);
        when(db.queryForList(eq(RULES_SQL), eq(tenant), eq("depth.trigger"))).thenReturn(List.of(rule));

        AutomationExecutionService service = new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
        service.executeEvent(tenant, "depth.trigger", "evt-depth", Map.of("_automationDepth", "malformed"));

        verify(db, never()).update(anyString(), any(Object[].class));
        verify(db, never()).queryForList(eq(CONDITIONS_SQL), eq(ruleId));
    }

    @Test
    void invalidNumericConditionDoesNotStartRun() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        String eventId = "evt-invalid";
        Map<String,Object> rule = new HashMap<>();
        rule.put("id", ruleId); rule.put("max_depth", 3); rule.put("cooldown_seconds", 0);
        when(db.queryForList(eq(RULES_SQL), eq(tenant), eq("numeric.invalid"))).thenReturn(List.of(rule));
        when(db.queryForObject(eq(COOLDOWN_SQL), eq(Integer.class), eq(tenant), eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL), eq(ruleId))).thenReturn(List.of(Map.of(
                "field_name", "amount", "operator", "GREATER_THAN", "comparison_value", "invalid")));

        AutomationExecutionService service = new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
        service.executeEvent(tenant, "numeric.invalid", eventId, Map.of("amount", "100", "_automationDepth", 0));

        verify(db, never()).update(anyString(), any(Object[].class));
        verify(db, never()).queryForObject(eq(DUPLICATE_SQL), eq(Integer.class), eq(tenant), eq(ruleId), eq(eventId));
    }
 
    @Test
    void previewRuleIsTenantScopedAndNeverPerformsActions() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        String previewSql = "select id,name,trigger_event,active,cooldown_seconds,max_depth from automation_rules where id=? and tenant_id=?";
        Map<String,Object> rule = new HashMap<>();
        rule.put("id", ruleId); rule.put("name", "Fee alert"); rule.put("trigger_event", "finance.payment.confirmed");
        rule.put("active", true); rule.put("cooldown_seconds", 0); rule.put("max_depth", 3);
        when(db.queryForList(eq(previewSql), eq(ruleId), eq(tenant))).thenReturn(List.of(rule));
        when(db.queryForList(eq(CONDITIONS_SQL), eq(ruleId))).thenReturn(List.of(Map.of(
                "field_name", "amount", "operator", "GREATER_THAN", "comparison_value", "20")));
        when(db.queryForList(eq(ACTIONS_SQL), eq(ruleId))).thenReturn(List.of(Map.of("action_type", "SEND_NOTIFICATION", "action_config", "{}")));
        when(db.queryForObject(eq(COOLDOWN_SQL), eq(Integer.class), eq(tenant), eq(ruleId))).thenReturn(0);

        AutomationExecutionService service = new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
        Map<String,Object> result = service.previewRule(tenant, ruleId, Map.of("amount", "100", "_automationDepth", 0));

        assertEquals(true, result.get("wouldExecute"));
        assertEquals("DRY_RUN", result.get("mode"));
        assertEquals(List.of("SEND_NOTIFICATION"), result.get("actionTypes"));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void malformedDepthCannotBypassHardCapWhenRuleHasNoConfiguredLimit() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        Map<String,Object> rule = new HashMap<>();
        rule.put("id", ruleId); rule.put("max_depth", 0); rule.put("cooldown_seconds", 0);
        when(db.queryForList(eq(RULES_SQL), eq(tenant), eq("depth.unlimited"))).thenReturn(List.of(rule));

        AutomationExecutionService service = new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
        service.executeEvent(tenant, "depth.unlimited", "evt-depth", Map.of("_automationDepth", "-1"));

        verify(db, never()).update(anyString(), any(Object[].class));
        verify(db, never()).queryForList(eq(CONDITIONS_SQL), eq(ruleId));
    }

    @Test
    void legacySendWhatsAppActionFailsClosedInsteadOfCreatingInAppNotification() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        String eventId = "evt-whatsapp-placeholder";
        Map<String,Object> rule = new HashMap<>();
        rule.put("id", ruleId); rule.put("max_depth", 0); rule.put("cooldown_seconds", 0);
        when(db.queryForList(eq(RULES_SQL), eq(tenant), eq("whatsapp.trigger"))).thenReturn(List.of(rule));
        when(db.queryForObject(eq(COOLDOWN_SQL), eq(Integer.class), eq(tenant), eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL), eq(ruleId))).thenReturn(List.of());
        when(db.queryForObject(eq(DUPLICATE_SQL), eq(Integer.class), eq(tenant), eq(ruleId), eq(eventId))).thenReturn(0);
        when(db.queryForList(eq(ACTIONS_SQL), eq(ruleId))).thenReturn(List.of(Map.of(
                "action_type", "SEND_WHATSAPP", "action_config", "{}")));

        AutomationExecutionService service = new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
        service.executeEvent(tenant, "whatsapp.trigger", eventId, Map.of("_automationDepth", 0));

        verify(db, never()).update(startsWith("insert into notifications"), any(Object[].class));
        verify(db).update(eq("update automation_runs set status='FAILED',error_message=?,completed_at=now() where id=?"),
                contains("WhatsApp delivery is not configured; action is intentionally disabled"), any(UUID.class));
    }
}
