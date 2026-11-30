package com.projexa.coaching.automation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.service.AutomationEngine;
import com.projexa.coaching.automation.service.AutomationExecutionService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AutomationExecutionServiceTest {
    private static final String RULES_SQL = "select id,name,cooldown_seconds,max_depth from automation_rules where tenant_id=? and active=true and trigger_event=?";
    private static final String COOLDOWN_SQL = "select coalesce(cooldown_seconds,0) from automation_rules where tenant_id=? and id=?";
    private static final String SUCCESS_COUNT_SQL = "select count(*) from automation_runs where tenant_id=? and rule_id=? and status='SUCCESS' and started_at>?";
    private static final String CONDITIONS_SQL = "select field_name,operator,comparison_value from automation_conditions where rule_id=? order by group_no";
    private static final String ACTIONS_SQL = "select action_type,action_config from automation_actions where rule_id=? order by action_order";
    private static final String ACTION_LEDGER_SQL = "select count(*) from automation_run_actions where run_id=? and action_order=?";
    private static final String RULE_ACTIVE_SQL = "select active from automation_rules where id=? and tenant_id=?";
    private static final String CLAIM_SQL = "update automation_runs set status='RUNNING',claim_token=gen_random_uuid(),attempt_count=attempt_count+1,started_at=now(),claimed_at=now(),error_message=null where id in (select id from automation_runs where status='RETRY_WAIT' and next_attempt_at<=now() and attempt_count<5 and event_payload is not null and action_snapshot is not null order by next_attempt_at for update skip locked limit 10) returning id,tenant_id,rule_id,event_payload,action_snapshot,claim_token";

    private AutomationExecutionService service(JdbcTemplate db) {
        return new AutomationExecutionService(db, new ObjectMapper(), new AutomationEngine());
    }
    private Map<String,Object> rule(UUID id, int depth, int cooldown) {
        Map<String,Object> rule = new HashMap<>(); rule.put("id",id); rule.put("max_depth",depth); rule.put("cooldown_seconds",cooldown); return rule;
    }

    @Test
    void numericConditionUsesSharedEvaluatorAndExecutesMatchingRule() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        String eventId = "evt-100";
        when(db.queryForList(eq(RULES_SQL), eq(tenant), eq("numeric.trigger"))).thenReturn(List.of(rule(ruleId,3,300)));
        when(db.queryForObject(eq(COOLDOWN_SQL), eq(Integer.class), eq(tenant), eq(ruleId))).thenReturn(300);
        when(db.queryForObject(eq(SUCCESS_COUNT_SQL), eq(Integer.class), eq(tenant), eq(ruleId), any())).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL), eq(ruleId))).thenReturn(List.of(Map.of("field_name","amount","operator","GREATER_THAN","comparison_value","20")));
        when(db.queryForList(eq(ACTIONS_SQL), eq(ruleId))).thenReturn(List.of());

        service(db).executeEvent(tenant,"numeric.trigger",eventId,Map.of("amount","100","_automationDepth",0));

        verify(db).update(contains("event_payload,action_snapshot,claim_token"), any(UUID.class), eq(tenant), eq(ruleId), eq(eventId), eq("RUNNING"), anyString(), eq("[]"), any(UUID.class));
        verify(db).update(eq("update automation_runs set status='SUCCESS',completed_at=now(),claimed_at=null,claim_token=null,error_message=null where id=? and status='RUNNING' and claim_token=?"), any(UUID.class), any(UUID.class));
    }

    @Test
    void malformedAutomationDepthFailsClosed() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("depth.trigger"))).thenReturn(List.of(rule(ruleId,3,0)));
        service(db).executeEvent(tenant,"depth.trigger","evt-depth",Map.of("_automationDepth","malformed"));
        verify(db,never()).update(anyString(),any(Object[].class));
        verify(db,never()).queryForList(eq(CONDITIONS_SQL),eq(ruleId));
    }

    @Test
    void invalidNumericConditionDoesNotStartRun() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant = UUID.randomUUID(), ruleId = UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("numeric.invalid"))).thenReturn(List.of(rule(ruleId,3,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("field_name","amount","operator","GREATER_THAN","comparison_value","invalid")));
        service(db).executeEvent(tenant,"numeric.invalid","evt-invalid",Map.of("amount","100","_automationDepth",0));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void previewRuleIsTenantScopedAndNeverPerformsActions() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        String previewSql="select id,name,trigger_event,active,cooldown_seconds,max_depth from automation_rules where id=? and tenant_id=?";
        Map<String,Object> row=new HashMap<>(); row.put("id",ruleId);row.put("name","Fee reminder");row.put("trigger_event","finance.payment.confirmed");row.put("active",true);row.put("cooldown_seconds",0);row.put("max_depth",3);
        when(db.queryForList(eq(previewSql),eq(ruleId),eq(tenant))).thenReturn(List.of(row));
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("field_name","amount","operator","GREATER_THAN","comparison_value","20")));
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","SEND_EMAIL","action_config","{}")));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        Map<String,Object> result=service(db).previewRule(tenant,ruleId,Map.of("amount","100","_automationDepth",0));
        assertEquals(true,result.get("wouldExecute"));assertEquals("DRY_RUN",result.get("mode"));assertEquals(List.of("SEND_EMAIL"),result.get("actionTypes"));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void completedActionLedgerEntryPreventsActionReexecution() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("ledger.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","CREATE_TICKET","action_config","{\"title\":\"ticket\"}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(1);
        service(db).executeEvent(tenant,"ledger.trigger","evt-ledger",Map.of("_automationDepth",0));
        verify(db,never()).update(startsWith("insert into tickets"),any(Object[].class));
        verify(db,never()).update(startsWith("insert into automation_run_actions"),any(Object[].class));
    }

    @Test
    void retryableActionFailureSchedulesBoundedRetry() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("retry.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","CREATE_TICKET","action_config","{}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.update(startsWith("insert into tickets"),any(Object[].class))).thenThrow(new RuntimeException("database unavailable"));
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);
        service(db).executeEvent(tenant,"retry.trigger","evt-retry",Map.of("_automationDepth",0));
        verify(db).update(startsWith("update automation_runs set status='RETRY_WAIT'"),eq("RuntimeException"),eq(30),any(UUID.class),any(UUID.class));
        verify(db,never()).update(startsWith("insert into automation_run_actions"),any(Object[].class));
    }

    @Test
    void disabledLegacyWhatsAppActionFailsTerminally() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("whatsapp.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","SEND_WHATSAPP","action_config","{}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);
        service(db).executeEvent(tenant,"whatsapp.trigger","evt-whatsapp",Map.of("_automationDepth",0));
        verify(db,never()).update(startsWith("insert into notifications"),any(Object[].class));
        verify(db).update(startsWith("update automation_runs set status='FAILED'"),eq("UnsupportedOperationException"),any(UUID.class),any(UUID.class));
    }

    @Test
    void transientRuleStateLookupFailureSchedulesRetryInsteadOfCancelling() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("state.retry"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","CREATE_TICKET","action_config","{}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant)))
                .thenThrow(new org.springframework.dao.TransientDataAccessResourceException("database unavailable"));
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);

        service(db).executeEvent(tenant,"state.retry","evt-state-retry",Map.of("_automationDepth",0));

        verify(db).update(startsWith("update automation_runs set status='RETRY_WAIT'"),
                eq("TransientDataAccessResourceException"),eq(30),any(UUID.class),any(UUID.class));
        verify(db,never()).update(startsWith("update automation_runs set status='CANCELLED'"),any(Object[].class));
        verify(db,never()).update(startsWith("update automation_runs set status='SUCCESS'"),any(Object[].class));
    }

    @Test
    void transientStudentUserLookupFailureRetriesNotificationAction() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID(),studentId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("student.user.retry"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","SEND_EMAIL","action_config","{\"studentId\":\""+studentId+"\"}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(contains("select count(*) from students where id=? and tenant_id=?"),eq(Integer.class),eq(studentId),eq(tenant))).thenReturn(1);
        when(db.queryForObject(contains("select user_id from students where id=? and tenant_id=?"),eq(UUID.class),eq(studentId),eq(tenant)))
                .thenThrow(new org.springframework.dao.TransientDataAccessResourceException("database unavailable"));
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);

        service(db).executeEvent(tenant,"student.user.retry","evt-student-user-retry",Map.of("_automationDepth",0));

        verify(db).update(startsWith("update automation_runs set status='RETRY_WAIT'"),eq("TransientDataAccessResourceException"),eq(30),any(UUID.class),any(UUID.class));
        verify(db,never()).update(startsWith("insert into notifications"),any(Object[].class));
        verify(db,never()).update(startsWith("insert into automation_run_actions"),any(Object[].class));
        verify(db,never()).update(startsWith("update automation_runs set status='SUCCESS'"),any(Object[].class));
    }

    @Test
    void unknownSendPrefixActionFailsTerminallyInsteadOfRecordingSuccess() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("unknown.send.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","SEND_UNKNOWN","action_config","{}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);

        service(db).executeEvent(tenant,"unknown.send.trigger","evt-unknown-send",Map.of("_automationDepth",0));

        verify(db).update(startsWith("update automation_runs set status='FAILED'"),eq("UnsupportedOperationException"),any(UUID.class),any(UUID.class));
        verify(db,never()).update(startsWith("insert into notifications"),any(Object[].class));
        verify(db,never()).update(startsWith("update automation_runs set status='SUCCESS'"),any(Object[].class));
        verify(db,never()).update(startsWith("insert into automation_run_actions"),any(Object[].class));
    }

    @Test
    void unimplementedReceiptActionFailsTerminallyInsteadOfSuccess() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("receipt.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","GENERATE_RECEIPT","action_config","{}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);

        service(db).executeEvent(tenant,"receipt.trigger","evt-receipt",Map.of("_automationDepth",0));

        verify(db).update(startsWith("update automation_runs set status='FAILED'"),eq("UnsupportedOperationException"),any(UUID.class),any(UUID.class));
        verify(db,never()).update(startsWith("update automation_runs set status='SUCCESS'"),any(Object[].class));
        verify(db,never()).update(startsWith("insert into automation_run_actions"),any(Object[].class));
    }

    @Test
    void createFollowUpDropsCrossTenantAssignee() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID(),leadId=UUID.randomUUID(),assigneeId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("followup.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        String config="{\"leadId\":\""+leadId+"\",\"assignedUserId\":\""+assigneeId+"\",\"body\":\"follow up\"}";
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","CREATE_FOLLOW_UP","action_config",config)));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(contains("leads where id=? and tenant_id=?"),eq(Integer.class),eq(leadId),eq(tenant))).thenReturn(1);
        when(db.queryForObject(contains("users where id=? and tenant_id=? and status='ACTIVE'"),eq(Integer.class),eq(assigneeId),eq(tenant))).thenReturn(0);

        service(db).executeEvent(tenant,"followup.trigger","evt-followup",Map.of("_automationDepth",0));

        org.mockito.ArgumentCaptor<Object[]> args=org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(startsWith("insert into follow_ups"),args.capture());
        assertNull(args.getValue()[3],"Cross-tenant/inactive assignee must not be persisted");
    }

    @Test
    void staleClaimTokenAbortsActionInsideTransactionalFence() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        org.springframework.transaction.PlatformTransactionManager manager=mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());
        UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID(),newOwner=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("fenced.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","CREATE_TICKET","action_config","{}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(eq("select claim_token from automation_runs where id=? and status='RUNNING' for update"),eq(UUID.class),any(UUID.class))).thenReturn(newOwner);

        serviceWithTransactionManager(db,manager).executeEvent(tenant,"fenced.trigger","evt-fenced",Map.of("_automationDepth",0));

        verify(db).queryForObject(eq("select claim_token from automation_runs where id=? and status='RUNNING' for update"),eq(UUID.class),any(UUID.class));
        verify(db,never()).update(startsWith("insert into tickets"),any(Object[].class));
        verify(db,never()).update(startsWith("insert into automation_run_actions"),any(Object[].class));
        verify(db,never()).update(startsWith("update automation_runs set status='SUCCESS'"),any(Object[].class));
        verify(manager).rollback(any());
    }

    private AutomationExecutionService serviceWithTransactionManager(JdbcTemplate db,
            org.springframework.transaction.PlatformTransactionManager manager) {
        return new AutomationExecutionService(db,new ObjectMapper(),new AutomationEngine(),manager);
    }

    @Test
    void staleClaimsAreRecoveredAndRetryClaimIsBounded() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        when(db.queryForList(eq(CLAIM_SQL))).thenReturn(List.of());
        service(db).retryPendingRuns();
        verify(db).update(contains("where status='RUNNING' and claimed_at < now()-interval '10 minutes'"));
        verify(db).queryForList(eq(CLAIM_SQL));
    }

    @Test
    void malformedClaimedSnapshotsFailIndividuallyAndDoNotBlockBatch() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID badRun=UUID.randomUUID(), badTenant=UUID.randomUUID(), badRule=UUID.randomUUID();
        UUID badEntryRun=UUID.randomUUID(), badEntryTenant=UUID.randomUUID(), badEntryRule=UUID.randomUUID();
        UUID goodRun=UUID.randomUUID(), goodTenant=UUID.randomUUID(), goodRule=UUID.randomUUID();
        Map<String,Object> badRow=Map.of("id",badRun,"tenant_id",badTenant,"rule_id",badRule,
                "event_payload",Map.of("_automationDepth",0),"action_snapshot","{}","claim_token",UUID.randomUUID());
        Map<String,Object> badEntryRow=Map.of("id",badEntryRun,"tenant_id",badEntryTenant,"rule_id",badEntryRule,
                "event_payload",Map.of("_automationDepth",0),"action_snapshot",List.of("not-an-action"),"claim_token",UUID.randomUUID());
        Map<String,Object> goodRow=Map.of("id",goodRun,"tenant_id",goodTenant,"rule_id",goodRule,
                "event_payload",Map.of("_automationDepth",0),"action_snapshot",List.of(),"claim_token",UUID.randomUUID());
        when(db.queryForList(eq(CLAIM_SQL))).thenReturn(List.of(badRow,badEntryRow,goodRow));
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),eq(badRun))).thenReturn(2);
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),eq(badEntryRun))).thenReturn(2);

        assertDoesNotThrow(() -> service(db).retryPendingRuns());

        verify(db).update(startsWith("update automation_runs set status='FAILED'"),eq("IllegalArgumentException"),eq(badRun),any(UUID.class));
        verify(db).update(startsWith("update automation_runs set status='FAILED'"),eq("IllegalArgumentException"),eq(badEntryRun),any(UUID.class));
        verify(db).update(eq("update automation_runs set status='SUCCESS',completed_at=now(),claimed_at=null,claim_token=null,error_message=null where id=? and status='RUNNING' and claim_token=?"),eq(goodRun),any(UUID.class));
    }

    @Test
    void activeUserLookupUsesStatusColumnAndTenantScope() {
        JdbcTemplate db=mock(JdbcTemplate.class); UUID tenant=UUID.randomUUID(),ruleId=UUID.randomUUID();
        when(db.queryForList(eq(RULES_SQL),eq(tenant),eq("user.trigger"))).thenReturn(List.of(rule(ruleId,0,0)));
        when(db.queryForObject(eq(COOLDOWN_SQL),eq(Integer.class),eq(tenant),eq(ruleId))).thenReturn(0);
        when(db.queryForList(eq(CONDITIONS_SQL),eq(ruleId))).thenReturn(List.of());
        when(db.queryForList(eq(ACTIONS_SQL),eq(ruleId))).thenReturn(List.of(Map.of("action_type","SEND_EMAIL","action_config","{\"userId\":\""+UUID.randomUUID()+"\"}")));
        when(db.queryForObject(eq(RULE_ACTIVE_SQL),eq(Boolean.class),eq(ruleId),eq(tenant))).thenReturn(true);
        when(db.queryForObject(eq(ACTION_LEDGER_SQL),eq(Integer.class),any(UUID.class),eq(0))).thenReturn(0);
        when(db.queryForObject(contains("users where id=? and tenant_id=? and status='ACTIVE'"),eq(Integer.class),any(UUID.class),eq(tenant))).thenReturn(1);
        when(db.queryForObject(eq("select attempt_count from automation_runs where id=?"),eq(Integer.class),any(UUID.class))).thenReturn(1);
        service(db).executeEvent(tenant,"user.trigger","evt-user",Map.of("_automationDepth",0));
        verify(db).queryForObject(contains("users where id=? and tenant_id=? and status='ACTIVE'"),eq(Integer.class),any(UUID.class),eq(tenant));
    }
}