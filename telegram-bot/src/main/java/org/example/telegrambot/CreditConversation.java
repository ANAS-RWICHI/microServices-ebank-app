package org.example.telegrambot;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class CreditConversation {
    private static final Duration DRAFT_LIFETIME = Duration.ofMinutes(10);
    private final CreditMcp credit;
    private final Clock clock;
    private final Map<Long, Draft> drafts = new HashMap<>();

    CreditConversation(CreditMcp credit, Clock clock) {
        this.credit = credit;
        this.clock = clock;
    }

    String reply(long telegramId, String username, String message) {
        Instant now = clock.instant();
        drafts.values().removeIf(draft -> !draft.expiresAt.isAfter(now));
        String text = message.strip();
        String[] parts = text.split("\\s+", 2);
        String command = parts[0].split("@", 2)[0];
        try {
            return switch (command) {
                case "/start" -> parts.length == 2 ? link(telegramId, username, parts[1]) : welcome();
                case "/credit" -> start(telegramId, now);
                case "/confirm" -> confirm(telegramId);
                case "/cancel" -> cancel(telegramId);
                case "/status" -> status(telegramId, parts.length == 2 ? parts[1] : "");
                default -> command.startsWith("/") ? welcome() : input(telegramId, text);
            };
        } catch (RuntimeException exception) {
            return "The credit service is temporarily unavailable. Try the same command again.";
        }
    }

    private String status(long id, String value) {
        if (!value.matches("(?i)[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            return "Send /status followed by your full credit reference.";
        }
        UUID reference = UUID.fromString(value);
        return switch (credit.status(id, reference)) {
            case "PENDING" -> "Credit request " + reference + " is pending.";
            case "ACCEPTED" -> "Credit request " + reference + " was accepted.";
            case "REJECTED" -> "Credit request " + reference + " was rejected.";
            default -> "No credit request with that reference was found for your linked account.";
        };
    }

    private String link(long id, String username, String challenge) {
        return credit.claim(challenge, id, username)
                ? "Return to Angular, refresh the Telegram section, and confirm this account. Then send /credit here."
                : "This Telegram link is expired, already used, or unavailable. Check your link in Angular.";
    }

    private String start(long id, Instant now) {
        if (!credit.linked(id)) {
            return "Link Telegram in Angular under Credit requests and confirm the account there first.";
        }
        Draft draft = drafts.get(id);
        if (draft != null && draft.confirmationAttempted && draft.reference == null) {
            return "The last submission result is unknown. Send /confirm to retrieve its reference before starting again.";
        }
        drafts.put(id, new Draft(now.plus(DRAFT_LIFETIME)));
        return "Enter the credit amount, for example 3500.50.";
    }

    private String input(long id, String text) {
        Draft draft = drafts.get(id);
        if (draft == null || draft.reference != null) {
            return welcome();
        }
        if (draft.amount == null) {
            if (!text.matches("[0-9]{1,12}(\\.[0-9]{1,2})?") || new BigDecimal(text).signum() <= 0) {
                return "Enter a positive amount with up to two decimal places.";
            }
            draft.amount = new BigDecimal(text);
            return "Enter the duration as a whole number of months.";
        }
        if (draft.durationMonths == 0) {
            if (!text.matches("[0-9]{1,10}") || Long.parseLong(text) < 1 || Long.parseLong(text) > Integer.MAX_VALUE) {
                return "Enter a positive whole number of months.";
            }
            draft.durationMonths = Integer.parseInt(text);
        }
        return summary(draft);
    }

    private String summary(Draft draft) {
        return "Review your request: " + draft.amount.toPlainString() + " over " + draft.durationMonths
                + " months. Send /confirm to submit or /cancel to discard.";
    }

    private String confirm(long id) {
        Draft draft = drafts.get(id);
        if (draft == null || draft.durationMonths == 0) {
            return "There is no request ready to confirm. Send /credit to start.";
        }
        if (draft.reference == null) {
            draft.confirmationAttempted = true;
            draft.reference = credit.submit(id, draft.submissionId, draft.amount, draft.durationMonths);
        }
        return "Credit request submitted. Your reference is " + draft.reference + ".";
    }

    private String cancel(long id) {
        Draft draft = drafts.get(id);
        if (draft != null && draft.confirmationAttempted) {
            return draft.reference == null
                    ? "This request was already confirmed. Send /confirm to retrieve the result."
                    : "This request was already submitted. Your reference is " + draft.reference + ".";
        }
        drafts.remove(id);
        return "Draft cleared. Send /credit to start a new request.";
    }

    private static String welcome() {
        return "Send /credit to request credit or /status followed by a reference to check it. Link Telegram from Angular first.";
    }

    private static final class Draft {
        private final UUID submissionId = UUID.randomUUID();
        private final Instant expiresAt;
        private BigDecimal amount;
        private int durationMonths;
        private boolean confirmationAttempted;
        private UUID reference;

        private Draft(Instant expiresAt) {
            this.expiresAt = expiresAt;
        }
    }
}
