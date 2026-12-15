package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

class FinanceInvoiceReminderPreflightServiceSpringWiringTest {

    @Test
    void springUsesTheProductionJdbcConstructorWhenCompatibilityConstructorExists() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class));
            context.register(FinanceInvoiceReminderPreflightService.class);
            context.refresh();

            assertNotNull(context.getBean(FinanceInvoiceReminderPreflightService.class));
        }
    }
}
