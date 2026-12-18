package org.example.creditservice;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record CreditView(
        UUID reference,
        String clientUsername,
        BigDecimal amount,
        int durationMonths,
        Instant submittedAt,
        CreditStatus status,
        String reason,
        Instant decidedAt
) {
}
