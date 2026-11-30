package com.projexa.coaching.automation;

import com.projexa.coaching.automation.domain.AutomationEnums;
import com.projexa.coaching.automation.service.AutomationEngine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutomationEngineTest {
    private final AutomationEngine engine = new AutomationEngine();

    @Test
    void evaluatesBasicOperators() {
        assertTrue(engine.evaluate(AutomationEnums.Operator.EQUALS, "PAID", "PAID"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.CONTAINS, "attendance-low", "low"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.IS_EMPTY, null, "x"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.NOT_EQUALS, "A", "A"));
    }

    @Test
    void numericOperatorsCompareNumbersNotLexicalStrings() {
        assertTrue(engine.evaluate(AutomationEnums.Operator.GREATER_THAN, "100", "20"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.LESS_THAN, "9", "10"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.GREATER_THAN_OR_EQUAL, "5", "5"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.LESS_THAN_OR_EQUAL, "5", "5"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.GREATER_THAN, "100", "100"));
    }

    @Test
    void betweenIsInclusiveAndRejectsInvalidBounds() {
        assertTrue(engine.evaluate(AutomationEnums.Operator.BETWEEN, "10", "5,10"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.BETWEEN, "7.5", "5,10"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.BETWEEN, "11", "5,10"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.BETWEEN, "7", "10,5"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.BETWEEN, "7", "invalid,10"));
    }

    @Test
    void inAndNotInUseTrimmedExactValues() {
        assertTrue(engine.evaluate(AutomationEnums.Operator.IN, "PAID", "PENDING, PAID, FAILED"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.IN, "paid", "PENDING, PAID"));
        assertTrue(engine.evaluate(AutomationEnums.Operator.NOT_IN, "CANCELLED", "PENDING, PAID"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.NOT_IN, "PAID", "PENDING, PAID"));
    }

    @Test
    void numericOperatorsFailClosedOnInvalidNumbers() {
        assertFalse(engine.evaluate(AutomationEnums.Operator.GREATER_THAN, "100", "not-a-number"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.LESS_THAN, "not-a-number", "10"));
        assertFalse(engine.evaluate(AutomationEnums.Operator.BETWEEN, "7", "5"));
    }
}
