package org.example.creditservice;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

@Component
public class TelegramCreditTools {
    private final TelegramLinkService links;

    TelegramCreditTools(TelegramLinkService links) {
        this.links = links;
    }

    @McpTool(name = "claim_telegram_link", description = "Claim a temporary E-Bank link using Telegram sender identity")
    public String claim(String challenge, long telegramId, String username) {
        return links.claim(challenge, telegramId, username) ? "claimed" : "unavailable";
    }

    @McpTool(name = "is_telegram_linked", description = "Check whether the Telegram sender confirmed their link in Angular")
    public String linked(long telegramId) {
        return links.linked(telegramId) ? "linked" : "unlinked";
    }

    @McpTool(name = "submit_telegram_credit", description = "Save an explicitly confirmed credit request for the linked Telegram sender")
    public String submit(long telegramId, String submissionId, String amount, int durationMonths) {
        return links.submit(telegramId, UUID.fromString(submissionId),
                new CreditSubmission(new BigDecimal(amount), durationMonths)).toString();
    }

    @McpTool(name = "get_telegram_credit_status", description = "Find the status of a credit request owned by the linked Telegram sender")
    public String status(long telegramId, String reference) {
        return links.creditStatus(telegramId, UUID.fromString(reference));
    }
}
