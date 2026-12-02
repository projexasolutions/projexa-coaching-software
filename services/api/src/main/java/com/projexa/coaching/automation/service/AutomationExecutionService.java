package com.projexa.coaching.automation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.domain.AutomationEnums;
import com.projexa.coaching.whatsapp.WhatsAppMessageQueueService;
import com.projexa.coaching.finance.reminders.FinanceInvoiceReminderQueueGuard;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class AutomationExecutionService {
    private static final int MAX_ATTEMPTS = 5;
    private static final String RULES_SQL = "select id,name,cooldown_seconds,max_depth from automation_rules where tenant_id=? and active=true and trigger_event=?";
    private static final String CONDITIONS_SQL = "select field_name,operator,comparison_value from automation_conditions where rule_id=? order by group_no";
    private static final String ACTIONS_SQL = "select action_type,action_config from automation_actions where rule_id=? order by action_order";
    private static final String COOLDOWN_SQL = "select coalesce(cooldown_seconds,0) from automation_rules where tenant_id=? and id=?";
    private static final String SUCCESS_COUNT_SQL = "select count(*) from automation_runs where tenant_id=? and rule_id=? and ((status='SUCCESS' and started_at>?) or status='RUNNING')";
    private static final String SUCCESS_COUNT_SCOPED_SQL = "select count(*) from automation_runs where tenant_id=? and rule_id=? and ((status='SUCCESS' and started_at>?) or status='RUNNING') and event_payload->>'_automationCooldownKey'=?";
    private static final String ACTION_LEDGER_COUNT_SQL = "select count(*) from automation_run_actions where run_id=? and action_order=?";
    private static final String RULE_ACTIVE_SQL = "select active from automation_rules where id=? and tenant_id=?";
    private static final String CLAIM_RETRIES_SQL =
        "update automation_runs set status='RUNNING',claim_token=gen_random_uuid(),attempt_count=attempt_count+1,started_at=now(),claimed_at=now(),error_message=null " +
        "where id in (select id from automation_runs where status='RETRY_WAIT' and next_attempt_at<=now() " +
        "and attempt_count<5 and event_payload is not null and action_snapshot is not null order by next_attempt_at " +
        "for update skip locked limit 10) returning id,tenant_id,rule_id,event_payload,action_snapshot,claim_token";

    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final AutomationEngine conditionEngine;
    private final TransactionTemplate actionTransaction;
    private final TransactionTemplate reservationTransaction;
    private final WhatsAppMessageQueueService whatsappQueue;

    @Autowired
    public AutomationExecutionService(JdbcTemplate db, ObjectMapper mapper, AutomationEngine conditionEngine,
                                     PlatformTransactionManager transactionManager,
                                     WhatsAppMessageQueueService whatsappQueue) {
        this(db, mapper, conditionEngine, new TransactionTemplate(transactionManager), boundedReservationTemplate(transactionManager), whatsappQueue);
    }

    public AutomationExecutionService(JdbcTemplate db, ObjectMapper mapper, AutomationEngine conditionEngine,
                                     PlatformTransactionManager transactionManager) {
        this(db, mapper, conditionEngine, new TransactionTemplate(transactionManager), boundedReservationTemplate(transactionManager), null);
    }

    public AutomationExecutionService(JdbcTemplate db, ObjectMapper mapper, AutomationEngine conditionEngine,
                                     WhatsAppMessageQueueService whatsappQueue) {
        this(db, mapper, conditionEngine, (TransactionTemplate) null, (TransactionTemplate) null, whatsappQueue);
    }

    public AutomationExecutionService(JdbcTemplate db, ObjectMapper mapper, AutomationEngine conditionEngine) {
        this(db, mapper, conditionEngine, (TransactionTemplate) null, (TransactionTemplate) null, null);
    }

    private AutomationExecutionService(JdbcTemplate db, ObjectMapper mapper, AutomationEngine conditionEngine,
                                       TransactionTemplate actionTransaction, TransactionTemplate reservationTransaction,
                                       WhatsAppMessageQueueService whatsappQueue) {
        this.db = db;
        this.mapper = mapper;
        this.conditionEngine = conditionEngine;
        this.actionTransaction = actionTransaction;
        this.reservationTransaction = reservationTransaction;
        this.whatsappQueue = whatsappQueue;
    }

    private static TransactionTemplate boundedReservationTemplate(PlatformTransactionManager manager) {
        TransactionTemplate template = new TransactionTemplate(manager);
        template.setTimeout(5);
        return template;
    }

    @RabbitListener(queues="projexa.automation")
    public void consume(Map<String,Object> event) {
        UUID tenant = UUID.fromString(String.valueOf(event.get("tenantId")));
        String type = String.valueOf(event.get("eventType"));
        String id = String.valueOf(event.get("id"));
        executeEvent(tenant, type, id, event.get("payload"));
    }

    public void executeEvent(UUID tenant, String eventType, String eventId, Object payload) {
        List<Map<String,Object>> rules = db.queryForList(RULES_SQL, tenant, eventType);
        OptionalInt parsedDepth = eventDepth(payload);
        if (parsedDepth.isEmpty() || parsedDepth.getAsInt() >= 100) return;
        int depth = parsedDepth.getAsInt();

        for (Map<String,Object> rule : rules) {
            UUID ruleId = (UUID) rule.get("id");
            int maxDepth = rule.get("max_depth") == null ? 0 : ((Number) rule.get("max_depth")).intValue();
            if (maxDepth > 0 && depth >= maxDepth) continue;
            if (cooldownActive(tenant, ruleId, payload)) continue;
            List<Map<String,Object>> conditions = db.queryForList(CONDITIONS_SQL, ruleId);
            if (!matches(conditions, payload)) continue;

            List<Map<String,Object>> actionSnapshot = snapshotActions(ruleId);
            UUID runId = UUID.randomUUID();
            UUID claimToken = UUID.randomUUID();
            if (!reserveRun(tenant, ruleId, eventId, payload, actionSnapshot, runId, claimToken)) continue;
            processRun(runId, tenant, ruleId, payload, actionSnapshot, claimToken);
        }
    }

    private boolean reserveRun(UUID tenant, UUID ruleId, String eventId, Object payload,
                              List<Map<String,Object>> actionSnapshot, UUID runId, UUID claimToken) {
        try {
            if (reservationTransaction == null) {
                if (cooldownActive(tenant, ruleId, payload)) return false;
                insertRun(tenant, ruleId, eventId, payload, actionSnapshot, runId, claimToken);
                return true;
            }
            Boolean reserved = reservationTransaction.execute(status -> {
                db.queryForList("select pg_advisory_xact_lock(hashtext(?::text),hashtext(?::text))",
                        tenant.toString(), ruleId.toString());
                if (cooldownActive(tenant, ruleId, payload)) return false;
                insertRun(tenant, ruleId, eventId, payload, actionSnapshot, runId, claimToken);
                return true;
            });
            return Boolean.TRUE.equals(reserved);
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    private void insertRun(UUID tenant, UUID ruleId, String eventId, Object payload,
                           List<Map<String,Object>> actionSnapshot, UUID runId, UUID claimToken) {
        db.update("insert into automation_runs(id,tenant_id,rule_id,event_id,status,attempt_count,started_at,event_payload,action_snapshot,next_attempt_at,claimed_at,claim_token) " +
                 "values(?,?,?,?,?,1,now(),?::jsonb,?::jsonb,now(),now(),?)",
                 runId, tenant, ruleId, eventId, "RUNNING", json(payload), json(actionSnapshot), claimToken);
    }

    @Scheduled(fixedDelay=15000)
    public void retryPendingRuns() {
        recoverStaleClaims();
        List<Map<String,Object>> claimed;
        try {
            claimed = db.queryForList(CLAIM_RETRIES_SQL);
        } catch (Exception claimFailure) {
            return;
        }
        for (Map<String,Object> row : claimed) {
            UUID runId = (UUID) row.get("id");
            UUID tenant = (UUID) row.get("tenant_id");
            UUID ruleId = (UUID) row.get("rule_id");
            UUID claimToken = UUID.fromString(String.valueOf(row.get("claim_token")));
            Object payload;
            List<Map<String,Object>> actions;
            try {
                payload = readJson(row.get("event_payload"));
                actions = readActionSnapshot(row.get("action_snapshot"));
            } catch (Exception invalidSnapshot) {
                // Fail this claimed run without aborting the rest of the batch.
                markFailure(runId, claimToken, invalidSnapshot);
                continue;
            }
            processRun(runId, tenant, ruleId, payload, actions, claimToken);
        }
    }

    private void recoverStaleClaims() {
        db.update("update automation_runs set status=case when attempt_count>=5 then 'FAILED' else 'RETRY_WAIT' end," +
                  "next_attempt_at=now(),claimed_at=null,claim_token=null,completed_at=case when attempt_count>=5 then now() else null end," +
                  "error_message='Execution claim expired; recovery scheduled' " +
                  "where status='RUNNING' and claimed_at < now()-interval '10 minutes' " +
                  "and event_payload is not null and action_snapshot is not null");
    }

    private void processRun(UUID runId, UUID tenant, UUID ruleId, Object payload,
                            List<Map<String,Object>> actionSnapshot, UUID claimToken) {
        try {
            for (int i = 0; i < actionSnapshot.size(); i++) {
                if (!ruleActive(tenant, ruleId)) {
                    db.update("update automation_runs set status='CANCELLED',completed_at=now(),claimed_at=null,claim_token=null,error_message='Rule disabled during execution' where id=? and status='RUNNING' and claim_token=?", runId, claimToken);
                    return;
                }
                final int actionOrder = i;
                Map<String,Object> action = actionSnapshot.get(i);
                String type = String.valueOf(action.get("type"));
                String config = json(action.get("config"));
                Integer completed = db.queryForObject(ACTION_LEDGER_COUNT_SQL, Integer.class, runId, actionOrder);
                if (completed != null && completed > 0) continue;

                Runnable executeAndRecord = () -> {
                    if (actionTransaction != null) assertClaimOwnership(runId, claimToken);
                    perform(tenant, type, config, payload, "automation-" + runId + "-" + actionOrder);
                    db.update("insert into automation_run_actions(run_id,action_order,action_type) values(?,?,?)",
                              runId, actionOrder, type);
                };
                if (actionTransaction == null) {
                    executeAndRecord.run();
                } else {
                    actionTransaction.execute(status -> { executeAndRecord.run(); return null; });
                }
            }
            db.update("update automation_runs set status='SUCCESS',completed_at=now(),claimed_at=null,claim_token=null,error_message=null where id=? and status='RUNNING' and claim_token=?", runId, claimToken);
        } catch (LostClaimException lostClaim) {
            // A reclaimed worker must not alter the newer owner's state.
        } catch (Exception failure) {
            markFailure(runId, claimToken, failure);
        }
    }

    private void markFailure(UUID runId, UUID claimToken, Exception failure) {
        Integer attempts;
        try {
            attempts = db.queryForObject("select attempt_count from automation_runs where id=?", Integer.class, runId);
        } catch (Exception readFailure) {
            return;
        }
        int count = attempts == null ? MAX_ATTEMPTS : attempts;
        String message = failure.getClass().getSimpleName();
        boolean permanent = failure instanceof UnsupportedOperationException || failure instanceof IllegalArgumentException;
        if (permanent || count >= MAX_ATTEMPTS) {
            db.update("update automation_runs set status='FAILED',error_message=?,completed_at=now(),claimed_at=null,claim_token=null where id=? and status='RUNNING' and claim_token=?",
                      message, runId, claimToken);
            return;
        }
        int delay = Math.min(300, 30 * (1 << Math.max(0, count - 1)));
        db.update("update automation_runs set status='RETRY_WAIT',error_message=?,next_attempt_at=now()+(? * interval '1 second')," +
                  "completed_at=null,claimed_at=null,claim_token=null where id=? and status='RUNNING' and claim_token=?",
                  message, delay, runId, claimToken);
    }

    private void assertClaimOwnership(UUID runId, UUID claimToken) {
        UUID current;
        try {
            current = db.queryForObject(
                "select claim_token from automation_runs where id=? and status='RUNNING' for update",
                UUID.class, runId);
        } catch (EmptyResultDataAccessException noRunningClaim) {
            throw new LostClaimException();
        }
        if (current == null || !current.equals(claimToken)) throw new LostClaimException();
    }

    private static final class LostClaimException extends RuntimeException {
        private LostClaimException() { super("Automation execution claim was superseded"); }
    }

    private boolean ruleActive(UUID tenant, UUID ruleId) {
        try {
            Boolean active = db.queryForObject(RULE_ACTIVE_SQL, Boolean.class, ruleId, tenant);
            return Boolean.TRUE.equals(active);
        } catch (EmptyResultDataAccessException missingRule) {
            return false;
        }
    }

    private List<Map<String,Object>> snapshotActions(UUID ruleId) {
        List<Map<String,Object>> rows = db.queryForList(ACTIONS_SQL, ruleId);
        List<Map<String,Object>> snapshot = new ArrayList<>();
        for (Map<String,Object> row : rows) {
            Map<String,Object> item = new LinkedHashMap<>();
            item.put("type", String.valueOf(row.get("action_type")));
            item.put("config", readMap(row.get("action_config")));
            snapshot.add(item);
        }
        return snapshot;
    }

    private List<Map<String,Object>> readActionSnapshot(Object raw) {
        Object parsed = readJson(raw);
        if (!(parsed instanceof List<?> list)) throw new IllegalArgumentException("Invalid automation action snapshot");
        List<Map<String,Object>> actions = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?,?> map)) throw new IllegalArgumentException("Invalid action snapshot entry");
            Object typeValue = map.get("type");
            if (!(typeValue instanceof String type) || type.isBlank()) throw new IllegalArgumentException("Invalid action snapshot type");
            Object configValue = map.get("config");
            if (!(configValue instanceof Map<?,?> config)) throw new IllegalArgumentException("Invalid action snapshot configuration");
            Map<String,Object> normalized = new LinkedHashMap<>();
            normalized.put("type", type);
            normalized.put("config", mapper.convertValue(config, Map.class));
            actions.add(normalized);
        }
        return actions;
    }

    private Map<String,Object> readMap(Object raw) {
        if (raw instanceof Map<?,?> map) return mapper.convertValue(map, Map.class);
        if (raw == null) return Map.of();
        try { return mapper.readValue(String.valueOf(raw), Map.class); }
        catch (Exception invalid) { throw new IllegalArgumentException("Invalid action configuration"); }
    }

    private Object readJson(Object raw) {
        if (raw == null || raw instanceof Map<?,?> || raw instanceof List<?>) return raw;
        try { return mapper.readValue(String.valueOf(raw), Object.class); }
        catch (Exception invalid) { throw new IllegalArgumentException("Stored automation payload is invalid"); }
    }

    private String json(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (Exception invalid) { throw new IllegalArgumentException("Automation payload cannot be serialized"); }
    }

    private OptionalInt eventDepth(Object payload) {
        if (payload instanceof Map<?,?> map) {
            Object depthValue = map.get("_automationDepth");
            if (depthValue == null) return OptionalInt.of(0);
            try {
                int depth = Integer.parseInt(String.valueOf(depthValue));
                return depth >= 0 && depth < 100 ? OptionalInt.of(depth) : OptionalInt.empty();
            } catch (Exception ignored) { return OptionalInt.empty(); }
        }
        return OptionalInt.of(0);
    }

    public Map<String,Object> previewRule(UUID tenant, UUID ruleId, Object payload) {
        List<Map<String,Object>> rows = db.queryForList("select id,name,trigger_event,active,cooldown_seconds,max_depth from automation_rules where id=? and tenant_id=?", ruleId, tenant);
        if (rows.isEmpty()) throw new IllegalArgumentException("Automation rule not found");
        Map<String,Object> rule = rows.get(0);
        boolean active = Boolean.TRUE.equals(rule.get("active"));
        int maxDepth = rule.get("max_depth") == null ? 0 : ((Number) rule.get("max_depth")).intValue();
        OptionalInt depth = eventDepth(payload);
        boolean depthAllowed = depth.isPresent() && depth.getAsInt() < 100 && (maxDepth <= 0 || depth.getAsInt() < maxDepth);
        List<Map<String,Object>> conditions = db.queryForList(CONDITIONS_SQL, ruleId);
        boolean conditionMatch = matches(conditions, payload);
        boolean cooling = active && cooldownActive(tenant, ruleId, payload);
        List<Map<String,Object>> actions = db.queryForList(ACTIONS_SQL, ruleId);
        List<String> types = actions.stream().map(a -> String.valueOf(a.get("action_type"))).toList();
        boolean wouldExecute = active && depthAllowed && !cooling && conditionMatch;
        String reason = !active ? "Rule is inactive" : !depthAllowed ? "Recursion depth is invalid or limit reached" :
                cooling ? "Rule cooldown is active" : !conditionMatch ? "Conditions do not match" : "Ready";
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("ruleId", ruleId); result.put("name", rule.get("name")); result.put("triggerEvent", rule.get("trigger_event"));
        result.put("active", active); result.put("conditionsMatched", conditionMatch); result.put("depthAllowed", depthAllowed);
        result.put("cooldownActive", cooling); result.put("wouldExecute", wouldExecute); result.put("reason", reason);
        result.put("actionTypes", types); result.put("mode", "DRY_RUN");
        return result;
    }

    private boolean cooldownActive(UUID tenant, UUID rule, Object payload) {
        Integer seconds = db.queryForObject(COOLDOWN_SQL, Integer.class, tenant, rule);
        if (seconds == null || seconds <= 0) return false;
        LocalDateTime since = LocalDateTime.now().minusSeconds(seconds);
        String scopeKey = cooldownScopeKey(payload);
        Integer count = scopeKey == null
                ? db.queryForObject(SUCCESS_COUNT_SQL, Integer.class, tenant, rule, since)
                : db.queryForObject(SUCCESS_COUNT_SCOPED_SQL, Integer.class, tenant, rule, since, scopeKey);
        return count != null && count > 0;
    }

    private String cooldownScopeKey(Object payload) {
        if (!(payload instanceof Map<?,?> map) || map.get("_automationCooldownKey") == null) return null;
        Object raw = map.get("_automationCooldownKey");
        if (!(raw instanceof String key) || !key.matches("^[A-Za-z0-9._:-]{1,128}$")) {
            throw new IllegalArgumentException("Automation cooldown scope key is invalid");
        }
        return key;
    }

    private boolean matches(List<Map<String,Object>> conditions, Object payload) {
        if (conditions.isEmpty()) return true;
        Map<?,?> map = payload instanceof Map<?,?> m ? m : Map.of("value", String.valueOf(payload));
        for (Map<String,Object> condition : conditions) {
            Object actual = map.get(String.valueOf(condition.get("field_name")));
            AutomationEnums.Operator operator;
            try { operator = AutomationEnums.Operator.valueOf(String.valueOf(condition.get("operator"))); }
            catch (IllegalArgumentException invalidOperator) { return false; }
            if (!conditionEngine.evaluate(operator, actual, condition.get("comparison_value"))) return false;
        }
        return true;
    }

    private void perform(UUID tenant, String type, Object raw, Object payload, String idempotencyKey) {
        try {
            AutomationEnums.Action.valueOf(type);
        } catch (IllegalArgumentException unknownAction) {
            throw new UnsupportedOperationException("Automation action is not implemented: " + type);
        }
        Map<String,Object> config = readMap(raw);
        UUID user = uuid(config.get("userId"));
        UUID student = uuid(config.get("studentId"));
        UUID lead = uuid(config.get("leadId"));
        UUID ticket = uuid(config.get("ticketId"));
        UUID assignee = uuid(config.get("assignedUserId"));
        String title = String.valueOf(config.getOrDefault("title", "Automation"));
        String body = String.valueOf(config.getOrDefault("body", String.valueOf(payload)));
        if (type.equals("SEND_WHATSAPP_TEMPLATE")) {
            FinanceInvoiceReminderQueueGuard.assertQueueAllowed(payload);
            enqueueWhatsAppTemplate(tenant, config, payload, idempotencyKey);
            return;
        }
        if (type.equals("SEND_WHATSAPP")) throw new UnsupportedOperationException("Legacy WhatsApp action is intentionally disabled");
        if (type.startsWith("SEND_") || type.equals("CREATE_ALERT") || type.equals("GENERATE_REPORT") || type.equals("SEND_REPORT")) {
            if (user != null && !userBelongsToTenant(tenant, user)) user = null;
            if (student != null && !studentBelongsToTenant(tenant, student)) student = null;
            if (lead != null && !leadBelongsToTenant(tenant, lead)) lead = null;
            if (ticket != null && !ticketBelongsToTenant(tenant, ticket)) ticket = null;
            if (assignee != null && !userBelongsToTenant(tenant, assignee)) assignee = null;
            if (user == null) user = studentUser(tenant, student);
            if (user != null) db.update("insert into notifications(id,tenant_id,user_id,type,title,body) values(?,?,?,?,?,?)", UUID.randomUUID(), tenant, user, type, title, body);
            return;
        }
        if (type.equals("ADD_TO_WATCHLIST") && student != null && studentBelongsToTenant(tenant, student)) {
            db.update("insert into student_watchlist(id,tenant_id,student_id,reason,active) values(?,?,?,?,true) on conflict(tenant_id,student_id) do update set reason=excluded.reason,active=true", UUID.randomUUID(), tenant, student, body); return;
        }
        if (type.equals("APPLY_ATTENDANCE_RESTRICTION") && student != null && studentBelongsToTenant(tenant, student)) {
            db.update("insert into student_attendance_restrictions(id,tenant_id,student_id,reason,active) values(?,?,?,?,true) on conflict(tenant_id,student_id) do update set reason=excluded.reason,active=true", UUID.randomUUID(), tenant, student, body); return;
        }
        if (type.equals("REMOVE_ATTENDANCE_RESTRICTION") && student != null && studentBelongsToTenant(tenant, student)) {
            db.update("update student_attendance_restrictions set active=false where tenant_id=? and student_id=?", tenant, student); return;
        }
        if (type.equals("CREATE_FOLLOW_UP") && lead != null && leadBelongsToTenant(tenant, lead)) {
            if (assignee != null && !userBelongsToTenant(tenant, assignee)) assignee = null;
            db.update("insert into follow_ups(id,tenant_id,lead_id,assigned_user_id,due_at,status,notes) values(?,?,?,?,?,'PENDING',?)", UUID.randomUUID(), tenant, lead, assignee, LocalDateTime.now().plusDays(1), body); return;
        }
        if (type.equals("ASSIGN_LEAD") && lead != null && assignee != null && leadBelongsToTenant(tenant, lead) && userBelongsToTenant(tenant, assignee)) {
            db.update("update leads set counsellor_user_id=?,updated_at=now() where id=? and tenant_id=?", assignee, lead, tenant); return;
        }
        if (type.equals("MOVE_PIPELINE_STAGE") && lead != null && leadBelongsToTenant(tenant, lead)) {
            db.update("update leads set stage=?,updated_at=now() where id=? and tenant_id=?", String.valueOf(config.getOrDefault("stage", "FOLLOW_UP")), lead, tenant); return;
        }
        if (type.equals("CREATE_TICKET") && (user == null || userBelongsToTenant(tenant, user)) && (assignee == null || userBelongsToTenant(tenant, assignee))) {
            db.update("insert into tickets(id,tenant_id,created_by,assigned_to,subject,description,priority,status) values(?,?,?,?,?,?,?,?)", UUID.randomUUID(), tenant, user, assignee, title, body, String.valueOf(config.getOrDefault("priority", "NORMAL")), "OPEN"); return;
        }
        if (type.equals("ASSIGN_TICKET") && ticket != null && assignee != null && ticketBelongsToTenant(tenant, ticket) && userBelongsToTenant(tenant, assignee)) {
            db.update("update tickets set assigned_to=?,updated_at=now() where id=? and tenant_id=?", assignee, ticket, tenant); return;
        }
        if (type.equals("ESCALATE_TICKET") && ticket != null && ticketBelongsToTenant(tenant, ticket)) {
            db.update("update tickets set priority='HIGH',status='ESCALATED',updated_at=now() where id=? and tenant_id=?", ticket, tenant); return;
        }
        if (type.equals("ASSIGN_TASK") && (assignee == null || userBelongsToTenant(tenant, assignee)) && (student == null || studentBelongsToTenant(tenant, student)) && (lead == null || leadBelongsToTenant(tenant, lead))) {
            db.update("insert into staff_tasks(id,tenant_id,assigned_to,student_id,lead_id,title,due_at,status) values(?,?,?,?,?,?,?,'OPEN')", UUID.randomUUID(), tenant, assignee, student, lead, title, LocalDateTime.now().plusDays(1)); return;
        }
        throw new UnsupportedOperationException("Automation action is not implemented: " + type);
    }

    private void enqueueWhatsAppTemplate(UUID tenant, Map<String,Object> config, Object payload,
                                        String idempotencyKey) {
        if (whatsappQueue == null) throw new UnsupportedOperationException("WhatsApp queue is not configured for this automation worker");
        String mode = String.valueOf(config.getOrDefault("recipientMode", "PAYLOAD_PATH"));
        String studentIdPath = config.get("studentIdPath") == null ? "studentId" : requiredString(config.get("studentIdPath"), "studentIdPath");
        UUID resolvedStudentId = null;
        UUID resolvedParentId = null;
        String recipientOwnerType;
        Map<String,Object> studentContext = null;
        String recipient;
        if ("PAYLOAD_PATH".equals(mode)) {
            recipientOwnerType = "PAYLOAD_PATH";
            String recipientPath = requiredString(config.get("recipientPath"), "recipientPath");
            recipient = scalarString(resolvePath(payload, recipientPath), "recipient");
        } else if ("STUDENT_PHONE".equals(mode) || "PRIMARY_GUARDIAN_PHONE".equals(mode)) {
            resolvedStudentId = studentIdFromPayload(payload, studentIdPath);
            studentContext = activeStudentContext(tenant, resolvedStudentId);
            if ("STUDENT_PHONE".equals(mode)) {
                recipientOwnerType = "STUDENT";
                recipient = scalarString(studentContext.get("phone"), "recipient");
            } else {
                recipientOwnerType = "PRIMARY_GUARDIAN";
                List<Map<String,Object>> guardians = db.queryForList(
                    "select p.id,p.phone from student_parents sp join students s on s.id=sp.student_id and s.tenant_id=sp.tenant_id join parents p on p.id=sp.parent_id and p.tenant_id=sp.tenant_id where sp.tenant_id=? and s.id=? and s.status='ACTIVE' and sp.is_primary=true and p.phone is not null",
                    tenant, resolvedStudentId);
                if (guardians.size() != 1) throw new IllegalArgumentException("Exactly one primary guardian phone is required");
                resolvedParentId = uuid(guardians.get(0).get("id"));
                if (resolvedParentId == null) throw new IllegalArgumentException("Primary guardian identity is invalid");
                recipient = scalarString(guardians.get(0).get("phone"), "recipient");
            }
        } else {
            throw new IllegalArgumentException("WhatsApp recipient mode is invalid");
        }
        if (!recipient.matches("^\\+[1-9][0-9]{7,14}$")) throw new IllegalArgumentException("WhatsApp recipient must be E.164");
        String templateName = requiredString(config.get("templateName"), "templateName");
        String language = requiredString(config.get("language"), "language");
        Object rawParameters = config.get("parameters");
        if (!(rawParameters instanceof Map<?,?> parameterMap) || parameterMap.size() > 20) {
            throw new IllegalArgumentException("WhatsApp parameters must be a map with at most 20 entries");
        }
        Map<String,String> parameters = new TreeMap<>();
        for (Map.Entry<?,?> entry : parameterMap.entrySet()) {
            if (!(entry.getKey() instanceof String key) || !key.matches("^[a-z][a-z0-9_]{0,63}$")
                    || !(entry.getValue() instanceof String path)) {
                throw new IllegalArgumentException("WhatsApp parameter mapping is invalid");
            }
            Object value = resolveWhatsAppParameter(tenant, payload, path, studentIdPath, resolvedStudentId, studentContext);
            parameters.put(key, scalarString(value, "parameter"));
        }
        if (!templateName.matches("^[a-z0-9_]{1,128}$")
                || !language.matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")) {
            throw new IllegalArgumentException("WhatsApp template name or language is invalid");
        }
        ReminderMetadata reminder = reminderMetadata(payload);
        AssignmentMetadata assignment = assignmentMetadata(payload);
        if (assignment != null) {
            if (reminder != null) throw new IllegalArgumentException("A WhatsApp message cannot carry both finance and homework linkage.");
            if (resolvedStudentId == null || !resolvedStudentId.equals(assignment.studentId()))
                throw new IllegalArgumentException("Homework assignment recipient must match the event student.");
            if (!"STUDENT".equals(recipientOwnerType) && !"PRIMARY_GUARDIAN".equals(recipientOwnerType))
                throw new IllegalArgumentException("Homework messages require a verified student or primary-guardian recipient.");
        }
        whatsappQueue.enqueue(tenant, new WhatsAppMessageQueueService.EnqueueRequest(
                recipient, templateName, language, parameters, idempotencyKey,
                reminder == null ? null : reminder.invoiceId(),
                reminder == null ? null : reminder.reminderKind(),
                reminder == null ? null : reminder.reminderDate(),
                reminder == null ? null : reminder.daysOverdue(),
                recipientOwnerType,resolvedStudentId,resolvedParentId,
                assignment == null ? null : assignment.assignmentId(),
                assignment == null ? null : assignment.batchId(),
                assignment == null ? null : assignment.dueAt()));
    }

    public record ReminderMetadata(UUID invoiceId, String reminderKind,
                                  java.time.LocalDate reminderDate, Integer daysOverdue) {}
    public record AssignmentMetadata(UUID assignmentId, UUID batchId, UUID studentId, LocalDateTime dueAt) {}

    /** Extracts homework linkage; final-send independently locks and revalidates its lifecycle. */
    public static AssignmentMetadata assignmentMetadata(Object payload) {
        if (!(payload instanceof Map<?,?> map)) return null;
        boolean present=map.containsKey("assignmentId")||map.containsKey("batchId")||map.containsKey("dueAt");
        if(!present)return null;
        Object assignmentValue=map.get("assignmentId"),batchValue=map.get("batchId"),studentValue=map.get("studentId");
        if(assignmentValue==null||batchValue==null||studentValue==null)
            throw new IllegalArgumentException("Homework assignment linkage is incomplete");
        try {
            UUID assignmentId=UUID.fromString(String.valueOf(assignmentValue));
            UUID batchId=UUID.fromString(String.valueOf(batchValue));
            UUID studentId=UUID.fromString(String.valueOf(studentValue));
            Object dueValue=map.get("dueAt");
            LocalDateTime dueAt=dueValue==null?null:dueValue instanceof LocalDateTime dt?dt:LocalDateTime.parse(String.valueOf(dueValue));
            return new AssignmentMetadata(assignmentId,batchId,studentId,dueAt);
        } catch(RuntimeException invalid) {
            throw new IllegalArgumentException("Homework assignment linkage is invalid");
        }
    }

    /**
     * Extracts immutable finance reminder linkage for the queue. Dispatch-time invoice
     * revalidation remains a separate gate; this helper does not authorize sending.
     */
    public static ReminderMetadata reminderMetadata(Object payload) {
        if (!(payload instanceof Map<?,?> map)) return null;
        Object kindValue = map.get("reminderKind");
        if (kindValue == null) return null;
        if (!(kindValue instanceof String kind) || !Set.of("DUE","OVERDUE").contains(kind)) return null;
        Object invoiceValue = map.get("invoiceId");
        Object dateValue = map.get("reminderDate");
        Object offsetValue = map.get("daysOverdue");
        if (invoiceValue == null || dateValue == null || offsetValue == null) {
            throw new IllegalArgumentException("Finance reminder linkage is incomplete");
        }
        UUID invoiceId;
        java.time.LocalDate reminderDate;
        int daysOverdue;
        try {
            invoiceId = UUID.fromString(String.valueOf(invoiceValue));
            reminderDate = java.time.LocalDate.parse(String.valueOf(dateValue));
            daysOverdue = offsetValue instanceof Number number
                    ? number.intValue() : Integer.parseInt(String.valueOf(offsetValue));
        } catch (RuntimeException invalidMetadata) {
            throw new IllegalArgumentException("Finance reminder linkage is invalid");
        }
        boolean due = "DUE".equals(kind) && daysOverdue == 0;
        boolean overdue = "OVERDUE".equals(kind) && Set.of(1,3,7).contains(daysOverdue);
        if (!due && !overdue) throw new IllegalArgumentException("Finance reminder offset is invalid");
        return new ReminderMetadata(invoiceId, kind, reminderDate, daysOverdue);
    }

    private UUID studentIdFromPayload(Object payload, String path) {
        String value = scalarString(resolvePath(payload, path), "student id");
        try { return UUID.fromString(value); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("Student ID mapping is invalid"); }
    }

    private Map<String,Object> activeStudentContext(UUID tenant, UUID studentId) {
        try {
            return db.queryForMap("select first_name,last_name,admission_number,phone from students where id=? and tenant_id=? and status='ACTIVE'",
                    studentId, tenant);
        } catch (EmptyResultDataAccessException missingOrInactive) {
            throw new IllegalArgumentException("Active student was not found for this institute");
        }
    }

    private Object resolveWhatsAppParameter(UUID tenant, Object payload, String path, String studentIdPath,
                                           UUID studentId, Map<String,Object> studentContext) {
        try { return resolvePath(payload, path); }
        catch (IllegalArgumentException missingPayloadPath) {
            if (!Set.of("student.name","student.firstName","student.lastName","student.admissionNumber").contains(path)) {
                throw missingPayloadPath;
            }
            UUID id = studentId == null ? studentIdFromPayload(payload, studentIdPath) : studentId;
            Map<String,Object> context = studentContext == null ? activeStudentContext(tenant, id) : studentContext;
            String first = String.valueOf(context.getOrDefault("first_name", ""));
            String last = String.valueOf(context.getOrDefault("last_name", ""));
            return switch (path) {
                case "student.name" -> (first + " " + last).trim();
                case "student.firstName" -> first;
                case "student.lastName" -> last;
                case "student.admissionNumber" -> context.get("admission_number");
                default -> throw missingPayloadPath;
            };
        }
    }

    private String requiredString(Object value, String field) {
        if (!(value instanceof String text) || text.isBlank()) throw new IllegalArgumentException(field + " is required");
        return text.trim();
    }

    private String scalarString(Object value, String field) {
        if (value == null || value instanceof Map<?,?> || value instanceof Collection<?> || value.getClass().isArray()) {
            throw new IllegalArgumentException("WhatsApp " + field + " mapping must resolve to a scalar value");
        }
        String text = String.valueOf(value);
        if (text.isBlank() || text.length() > 1024) throw new IllegalArgumentException("WhatsApp " + field + " mapping is empty or too long");
        return text;
    }

    private Object resolvePath(Object payload, String path) {
        if (path == null || !path.matches("^[A-Za-z0-9_]{1,64}(\\.[A-Za-z0-9_]{1,64}){0,5}$")) {
            throw new IllegalArgumentException("WhatsApp payload path is invalid");
        }
        Object current = payload;
        for (String segment : path.split("\\.")) {
            if (!(current instanceof Map<?,?> map) || !map.containsKey(segment)) {
                throw new IllegalArgumentException("WhatsApp payload path is missing");
            }
            current = map.get(segment);
        }
        return current;
    }

    private boolean userBelongsToTenant(UUID tenant, UUID user) {
        return count("select count(*) from users where id=? and tenant_id=? and status='ACTIVE'", user, tenant) > 0;
    }
    private boolean studentBelongsToTenant(UUID tenant, UUID student) { return count("select count(*) from students where id=? and tenant_id=?", student, tenant) > 0; }
    private boolean leadBelongsToTenant(UUID tenant, UUID lead) { return count("select count(*) from leads where id=? and tenant_id=?", lead, tenant) > 0; }
    private boolean ticketBelongsToTenant(UUID tenant, UUID ticket) { return count("select count(*) from tickets where id=? and tenant_id=?", ticket, tenant) > 0; }
    private int count(String sql, Object... args) { Integer n = db.queryForObject(sql, Integer.class, args); return n == null ? 0 : n; }
    private UUID uuid(Object value) { try { return value == null ? null : UUID.fromString(String.valueOf(value)); } catch (Exception invalid) { return null; } }
    private UUID studentUser(UUID tenant, UUID student) { if (student == null) return null; try { return db.queryForObject("select user_id from students where id=? and tenant_id=?", UUID.class, student, tenant); } catch (EmptyResultDataAccessException notFound) { return null; } }
}