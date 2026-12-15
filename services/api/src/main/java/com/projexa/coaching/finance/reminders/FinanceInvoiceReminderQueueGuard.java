package com.projexa.coaching.finance.reminders;

import java.util.Map;

/** Prevents finance reminder events from reaching the WhatsApp queue until dispatch-time balance checks exist. */
public final class FinanceInvoiceReminderQueueGuard {
    private FinanceInvoiceReminderQueueGuard() {}

    public static void assertQueueAllowed(Object payload) {
        if (payload instanceof Map<?,?> map) {
            Object kind=map.get("reminderKind");
            if ("DUE".equals(kind) || "OVERDUE".equals(kind)) {
                throw new UnsupportedOperationException(
                        "Finance invoice reminder queueing is blocked until dispatch-time balance revalidation is implemented");
            }
        }
    }
}
