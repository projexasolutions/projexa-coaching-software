package com.projexa.coaching.automation.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.service.AutomationExecutionService;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AutomationControllerTest {
    private final UUID tenant = UUID.randomUUID();
    private JdbcTemplate db;
    private AutomationController controller;

    @BeforeEach
    void setUp() {
        TenantContextHolder.set(tenant);
        db = mock(JdbcTemplate.class);
        controller = new AutomationController(db, mock(AutomationExecutionService.class), new ObjectMapper());
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void activationRequiresAtLeastOneActionAndIsTenantScoped() {
        UUID id=UUID.randomUUID();
        when(db.queryForObject(eq("select count(*) from automation_rules where id=? and tenant_id=?"),eq(Integer.class),eq(id),eq(tenant))).thenReturn(1);
        when(db.queryForObject(eq("select count(*) from automation_actions a join automation_rules r on r.id=a.rule_id where r.id=? and r.tenant_id=?"),eq(Integer.class),eq(id),eq(tenant))).thenReturn(0);
        var error=assertThrows(com.projexa.coaching.common.exceptions.ApiException.class,()->controller.activate(id,true));
        assertEquals("AUTOMATION_ACTION_REQUIRED",error.getCode());
        verify(db,never()).update(contains("update automation_rules set active"),any(Object[].class));
    }

    @Test
    void activationWithActionUpdatesOnlyTenantRuleAndDeactivationRemainsAllowed() {
        UUID id=UUID.randomUUID();
        when(db.queryForObject(eq("select count(*) from automation_rules where id=? and tenant_id=?"),eq(Integer.class),eq(id),eq(tenant))).thenReturn(1);
        when(db.queryForObject(eq("select count(*) from automation_actions a join automation_rules r on r.id=a.rule_id where r.id=? and r.tenant_id=?"),eq(Integer.class),eq(id),eq(tenant))).thenReturn(1);
        when(db.update(contains("update automation_rules set active"),any(Object[].class))).thenReturn(1);
        Map<String,Object> result=controller.activate(id,true);
        assertEquals(true,result.get("updated"));
        assertEquals(true,result.get("active"));
        var sql=org.mockito.ArgumentCaptor.forClass(String.class);
        var args=org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(sql.capture(),args.capture());
        assertTrue(sql.getValue().contains("where id=? and tenant_id=?"));
        assertEquals(tenant,args.getValue()[2]);
        when(db.queryForObject(eq("select count(*) from automation_rules where id=? and tenant_id=?"),eq(Integer.class),eq(id),eq(tenant))).thenReturn(1);
        Map<String,Object> disabled=controller.activate(id,false);
        assertEquals(true,disabled.get("updated"));
        assertEquals(false,disabled.get("active"));
    }

    @Test
    void activationOfMissingTenantRuleReturnsNotUpdated() {
        UUID id=UUID.randomUUID();
        when(db.queryForObject(eq("select count(*) from automation_rules where id=? and tenant_id=?"),eq(Integer.class),eq(id),eq(tenant))).thenReturn(0);
        Map<String,Object> result=controller.activate(id,true);
        assertEquals(false,result.get("updated"));
        assertEquals(false,result.get("active"));
        verify(db,never()).update(contains("update automation_rules set active"),any(Object[].class));
    }

    @Test
    void createMethodIsTransactional() throws Exception {
        assertNotNull(AutomationController.class.getMethod("create", AutomationController.CreateRule.class)
                .getAnnotation(Transactional.class));
    }

    @Test
    void createPersistsRuleConditionsAndActionsInOrder() {
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);
        var request = new AutomationController.CreateRule(
                "  Fee reminder  ", "  finance.payment.confirmed  ", 300, 3,
                List.of(new AutomationController.Condition("amount", "GREATER_THAN", "20")),
                List.of(new AutomationController.Action("SEND_EMAIL", "{\"template\":\"fee\"}"),
                        new AutomationController.Action("CREATE_TICKET", null)));

        Map<String, Object> response = controller.create(request);

        UUID id = (UUID) response.get("id");
        assertEquals(false, response.get("active"));
        assertNotNull(id);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db, times(4)).update(sql.capture(), args.capture());
        assertTrue(sql.getAllValues().get(0).contains("insert into automation_rules"));
        assertEquals(tenant, args.getAllValues().get(0)[1]);
        assertEquals("Fee reminder", args.getAllValues().get(0)[2]);
        assertEquals("finance.payment.confirmed", args.getAllValues().get(0)[3]);
        assertTrue(sql.getAllValues().get(1).contains("insert into automation_conditions"));
        assertEquals(id, args.getAllValues().get(1)[1]);
        assertTrue(sql.getAllValues().get(2).contains("insert into automation_actions"));
        assertEquals(0, args.getAllValues().get(2)[4]);
        assertEquals("{\"template\":\"fee\"}", args.getAllValues().get(2)[3]);
        assertTrue(sql.getAllValues().get(3).contains("insert into automation_actions"));
        assertEquals(1, args.getAllValues().get(3)[4]);
        assertEquals("{}", args.getAllValues().get(3)[3]);
    }

    @Test
    void whatsappTemplateActionConfigIsAcceptedAndPersisted() {
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        var request=new AutomationController.CreateRule("WhatsApp rule","attendance.absent",0,3,List.of(),
            List.of(new AutomationController.Action("SEND_WHATSAPP_TEMPLATE",
                "{\"recipientPath\":\"student.phone\",\"templateName\":\"attendance_absent\",\"language\":\"en\",\"parameters\":{\"student_name\":\"student.name\"}}")));
        controller.create(request);
        verify(db,times(2)).update(anyString(),any(Object[].class));
        var args=org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(startsWith("insert into automation_actions"),args.capture());
        assertEquals("SEND_WHATSAPP_TEMPLATE",args.getValue()[2]);
    }

    @Test
    void invalidWhatsAppTemplateMappingIsRejectedBeforeAnyInsert() {
        assertThrows(IllegalArgumentException.class,()->controller.create(new AutomationController.CreateRule(
            "Invalid WhatsApp rule","attendance.absent",0,1,List.of(),
            List.of(new AutomationController.Action("SEND_WHATSAPP_TEMPLATE",
                "{\"recipientPath\":\"student.phone\",\"templateName\":\"bad name\",\"language\":\"en\",\"parameters\":{}}")))));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void whatsappGuardianRecipientConfigurationIsAccepted() {
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        var request=new AutomationController.CreateRule("Guardian rule","attendance.absent",0,3,List.of(),
            List.of(new AutomationController.Action("SEND_WHATSAPP_TEMPLATE",
                "{\"recipientMode\":\"PRIMARY_GUARDIAN_PHONE\",\"studentIdPath\":\"studentId\",\"templateName\":\"attendance_absent\",\"language\":\"en\",\"parameters\":{\"student_name\":\"student.name\"}}")));
        controller.create(request);
        verify(db,times(2)).update(anyString(),any(Object[].class));
    }

    @Test
    void invalidWhatsAppRecipientModeOrStudentIdPathIsRejectedBeforeAnyInsert() {
        assertThrows(IllegalArgumentException.class,()->controller.create(new AutomationController.CreateRule(
            "Invalid rule","attendance.absent",0,1,List.of(),
            List.of(new AutomationController.Action("SEND_WHATSAPP_TEMPLATE",
                "{\"recipientMode\":\"UNSUPPORTED\",\"recipientPath\":\"phone\",\"templateName\":\"attendance_absent\",\"language\":\"en\",\"parameters\":{}}")))));
        assertThrows(IllegalArgumentException.class,()->controller.create(new AutomationController.CreateRule(
            "Invalid rule","attendance.absent",0,1,List.of(),
            List.of(new AutomationController.Action("SEND_WHATSAPP_TEMPLATE",
                "{\"recipientMode\":\"PRIMARY_GUARDIAN_PHONE\",\"studentIdPath\":\"missing.path.too.deep.field.value.extra\",\"templateName\":\"attendance_absent\",\"language\":\"en\",\"parameters\":{}}")))));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void invalidOperatorIsRejectedBeforeAnyInsert() {
        assertThrows(IllegalArgumentException.class, () -> controller.create(new AutomationController.CreateRule(
                "Invalid rule", "test.event", 0, 1,
                List.of(new AutomationController.Condition("amount", "UNKNOWN", "20")), List.of())));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void malformedActionConfigIsRejectedBeforeAnyInsert() {
        assertThrows(IllegalArgumentException.class, () -> controller.create(new AutomationController.CreateRule(
                "Invalid rule", "test.event", 0, 1, List.of(),
                List.of(new AutomationController.Action("SEND_EMAIL", "{not-json}")))));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void invalidActionTypeIsRejectedBeforeAnyInsert() {
        assertThrows(IllegalArgumentException.class, () -> controller.create(new AutomationController.CreateRule(
                "Invalid rule", "test.event", 0, 1, List.of(),
                List.of(new AutomationController.Action("SEND_UNSUPPORTED", "{}")))));
        verify(db, never()).update(anyString(), any(Object[].class));
    }
}
