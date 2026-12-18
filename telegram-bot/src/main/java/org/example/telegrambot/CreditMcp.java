package org.example.telegrambot;

import java.math.BigDecimal;
import java.util.UUID;

interface CreditMcp {
    boolean claim(String challenge, long telegramId, String username);

    boolean linked(long telegramId);

    UUID submit(long telegramId, UUID submissionId, BigDecimal amount, int durationMonths);

    String status(long telegramId, UUID reference);
}
