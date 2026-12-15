package com.projexa.coaching.automation.service;

import com.projexa.coaching.automation.domain.AutomationEnums.Operator;
import org.springframework.stereotype.Service;

import java.util.Arrays;

@Service
public class AutomationEngine {
    public boolean evaluate(Operator operator, Object actual, Object expected) {
        if (operator == Operator.IS_EMPTY) {
            return actual == null || actual.toString().isBlank();
        }
        if (operator == Operator.IS_NOT_EMPTY) {
            return actual != null && !actual.toString().isBlank();
        }
        if (actual == null) {
            return false;
        }

        String actualText = actual.toString();
        String expectedText = String.valueOf(expected);
        return switch (operator) {
            case EQUALS -> actualText.equals(expectedText);
            case NOT_EQUALS -> !actualText.equals(expectedText);
            case CONTAINS -> actualText.contains(expectedText);
            case NOT_CONTAINS -> !actualText.contains(expectedText);
            case IN -> values(expectedText).contains(actualText);
            case NOT_IN -> !values(expectedText).contains(actualText);
            case GREATER_THAN, LESS_THAN, GREATER_THAN_OR_EQUAL, LESS_THAN_OR_EQUAL ->
                    numericComparison(operator, actualText, expectedText);
            case BETWEEN -> between(actualText, expectedText);
            default -> false;
        };
    }

    private boolean numericComparison(Operator operator, String actual, String expected) {
        try {
            double a = Double.parseDouble(actual.trim());
            double b = Double.parseDouble(expected.trim());
            if (!Double.isFinite(a) || !Double.isFinite(b)) return false;
            return switch (operator) {
                case GREATER_THAN -> a > b;
                case LESS_THAN -> a < b;
                case GREATER_THAN_OR_EQUAL -> a >= b;
                case LESS_THAN_OR_EQUAL -> a <= b;
                default -> false;
            };
        } catch (NumberFormatException invalidNumber) {
            return false;
        }
    }

    private boolean between(String actual, String expected) {
        String[] bounds = expected.split(",", 2);
        if (bounds.length != 2) return false;
        try {
            double value = Double.parseDouble(actual.trim());
            double lower = Double.parseDouble(bounds[0].trim());
            double upper = Double.parseDouble(bounds[1].trim());
            return Double.isFinite(value) && Double.isFinite(lower) && Double.isFinite(upper)
                    && lower <= upper && value >= lower && value <= upper;
        } catch (NumberFormatException invalidNumber) {
            return false;
        }
    }

    private java.util.List<String> values(String expected) {
        return Arrays.stream(expected.split(",", -1)).map(String::trim).toList();
    }
}
