package com.projexa.coaching.automation.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.domain.AutomationEnums;
import com.projexa.coaching.automation.service.AutomationExecutionService;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/automations")
public class AutomationController {
    private final JdbcTemplate db;
    private final AutomationExecutionService engine;
    private final ObjectMapper mapper;

    public AutomationController(JdbcTemplate db, AutomationExecutionService engine, ObjectMapper mapper) {
        this.db = db;
        this.engine = engine;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('automation.manage')")
    public List<Map<String, Object>> list() {
        return db.queryForList("select * from automation_rules where tenant_id=? order by created_at desc",
                TenantContextHolder.getRequired());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('automation.manage')")
    @Transactional
    public Map<String, Object> create(@RequestBody CreateRule req) {
        if (req == null || req.name() == null || req.name().isBlank()
                || req.triggerEvent() == null || req.triggerEvent().isBlank()) {
            throw new IllegalArgumentException("Automation name and trigger event are required");
        }
        String name = req.name().trim();
        String triggerEvent = req.triggerEvent().trim();
        if (name.length() > 200) throw new IllegalArgumentException("Automation name must not exceed 200 characters");
        if (triggerEvent.length() > 100) throw new IllegalArgumentException("Trigger event must not exceed 100 characters");
        if (req.cooldownSeconds() < 0 || req.cooldownSeconds() > 86400)
            throw new IllegalArgumentException("Cooldown must be between 0 and 86400 seconds");
        if (req.maxDepth() < 0 || req.maxDepth() > 20)
            throw new IllegalArgumentException("Max depth must be between 0 and 20");

        List<Condition> conditions = req.conditions() == null ? List.of() : req.conditions();
        List<Action> actions = req.actions() == null ? List.of() : req.actions();
        if (conditions.size() > 50 || actions.size() > 50)
            throw new IllegalArgumentException("A rule may contain at most 50 conditions and 50 actions");
        List<String> actionConfigs = validateAndNormalize(conditions, actions);

        UUID tenant = TenantContextHolder.getRequired();
        UUID id = UUID.randomUUID();
        db.update("insert into automation_rules(id,tenant_id,name,trigger_event,active,cooldown_seconds,max_depth) values(?,?,?,?,?,?,?)",
                id, tenant, name, triggerEvent, false, req.cooldownSeconds(), req.maxDepth());
        for (Condition condition : conditions) {
            db.update("insert into automation_conditions(id,rule_id,field_name,operator,comparison_value) values(?,?,?,?,?)",
                    UUID.randomUUID(), id, condition.fieldName().trim(), condition.operator().trim(), condition.value());
        }
        for (int i = 0; i < actions.size(); i++) {
            Action action = actions.get(i);
            db.update("insert into automation_actions(id,rule_id,action_type,action_config,action_order) values(?,?,?,?,?)",
                    UUID.randomUUID(), id, action.type().trim(), actionConfigs.get(i), i);
        }
        return Map.of("id", id, "active", false);
    }

    private List<String> validateAndNormalize(List<Condition> conditions, List<Action> actions) {
        for (Condition condition : conditions) {
            if (condition == null || condition.fieldName() == null || condition.fieldName().isBlank()
                    || condition.operator() == null || condition.operator().isBlank()) {
                throw new IllegalArgumentException("Each condition requires a field name and operator");
            }
            if (condition.fieldName().trim().length() > 200)
                throw new IllegalArgumentException("Condition field name must not exceed 200 characters");
            if (condition.operator().trim().length() > 50)
                throw new IllegalArgumentException("Condition operator must not exceed 50 characters");
            try {
                AutomationEnums.Operator.valueOf(condition.operator().trim());
            } catch (IllegalArgumentException invalidOperator) {
                throw new IllegalArgumentException("Unsupported condition operator: " + condition.operator());
            }
        }

        List<String> normalizedConfigs = new ArrayList<>(actions.size());
        for (Action action : actions) {
            if (action == null || action.type() == null || action.type().isBlank())
                throw new IllegalArgumentException("Each action requires an action type");
            if (action.type().trim().length() > 100)
                throw new IllegalArgumentException("Action type must not exceed 100 characters");
            try {
                AutomationEnums.Action.valueOf(action.type().trim());
            } catch (IllegalArgumentException invalidAction) {
                throw new IllegalArgumentException("Unsupported action type: " + action.type());
            }
            String config = action.config() == null || action.config().isBlank() ? "{}" : action.config().trim();
            if (config.length() > 20000)
                throw new IllegalArgumentException("Action configuration must not exceed 20000 characters");
            try {
                JsonNode parsed = mapper.readTree(config);
                if (parsed == null || !parsed.isObject())
                    throw new IllegalArgumentException("Action configuration must be a JSON object");
                if ("SEND_WHATSAPP_TEMPLATE".equals(action.type().trim())) {
                    validateWhatsAppTemplateAction(parsed);
                }
            } catch (Exception invalidConfig) {
                if (invalidConfig instanceof IllegalArgumentException illegal) throw illegal;
                throw new IllegalArgumentException("Action configuration must be valid JSON", invalidConfig);
            }
            normalizedConfigs.add(config);
        }
        return normalizedConfigs;
    }

    private void validateWhatsAppTemplateAction(JsonNode config) {
        JsonNode recipientMode = config.get("recipientMode");
        String mode = recipientMode == null ? "PAYLOAD_PATH" : recipientMode.isTextual() ? recipientMode.asText() : "";
        JsonNode recipientPath = config.get("recipientPath");
        JsonNode studentIdPath = config.get("studentIdPath");
        boolean recipientValid = "PAYLOAD_PATH".equals(mode) ? validPath(recipientPath)
                : ("STUDENT_PHONE".equals(mode) || "PRIMARY_GUARDIAN_PHONE".equals(mode))
                    && validPath(studentIdPath == null ? mapper.valueToTree("studentId") : studentIdPath);
        JsonNode templateName = config.get("templateName");
        JsonNode language = config.get("language");
        JsonNode parameters = config.get("parameters");
        if (!recipientValid || templateName == null || !templateName.isTextual()
                || !templateName.asText().matches("^[a-z0-9_]{1,128}$")
                || language == null || !language.isTextual() || !language.asText().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")
                || parameters == null || !parameters.isObject() || parameters.size() > 20) {
            throw new IllegalArgumentException("WhatsApp template action configuration is invalid");
        }
        Iterator<Map.Entry<String,JsonNode>> fields = parameters.fields();
        while (fields.hasNext()) {
            Map.Entry<String,JsonNode> field = fields.next();
            if (!field.getKey().matches("^[a-z][a-z0-9_]{0,63}$") || !validWhatsAppParameterPath(field.getValue())) {
                throw new IllegalArgumentException("WhatsApp template parameter mapping is invalid");
            }
        }
    }

    private boolean validWhatsAppParameterPath(JsonNode node) {
        if (!validPath(node)) return false;
        String path = node.asText();
        if (!path.startsWith("student.")) return true;
        return Set.of("student.name","student.firstName","student.lastName","student.admissionNumber").contains(path);
    }

    private boolean validPath(JsonNode node) {
        return node != null && node.isTextual()
                && node.asText().matches("^[A-Za-z0-9_]{1,64}(\\.[A-Za-z0-9_]{1,64}){0,5}$");
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('automation.manage')")
    @Transactional
    public Map<String, Object> activate(@PathVariable UUID id, @RequestParam boolean active) {
        UUID tenant = TenantContextHolder.getRequired();
        Integer exists = db.queryForObject("select count(*) from automation_rules where id=? and tenant_id=?",
                Integer.class, id, tenant);
        if (exists == null || exists == 0) return Map.of("updated", false, "active", false);
        if (active) {
            Integer actions = db.queryForObject("select count(*) from automation_actions a join automation_rules r on r.id=a.rule_id where r.id=? and r.tenant_id=?",
                    Integer.class, id, tenant);
            if (actions == null || actions == 0)
                throw new com.projexa.coaching.common.exceptions.ApiException("AUTOMATION_ACTION_REQUIRED","An automation rule must contain at least one action before activation.");
        }
        int n = db.update("update automation_rules set active=?,updated_at=now() where id=? and tenant_id=?",
                active, id, tenant);
        return Map.of("updated", n > 0, "active", n > 0 && active);
    }

    @PostMapping("/{id}/test")
    @PreAuthorize("hasAuthority('automation.manage')")
    public Map<String, Object> test(@PathVariable UUID id, @RequestBody Map<String, Object> payload) {
        UUID tenant = TenantContextHolder.getRequired();
        return engine.previewRule(tenant, id, payload);
    }

    public record CreateRule(String name, String triggerEvent, int cooldownSeconds, int maxDepth,
                             List<Condition> conditions, List<Action> actions) {}
    public record Condition(String fieldName, String operator, String value) {}
    public record Action(String type, String config) {}
}
