package org.example.telegrambot;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreditConversationTest {
    private final CreditMcp credit = mock(CreditMcp.class);
    private final CreditConversation conversation = new CreditConversation(credit, Clock.systemUTC());

    @Test
    void submitsOnlyAfterExplicitConfirmation() {
        when(credit.linked(101)).thenReturn(true);
        UUID reference = UUID.randomUUID();
        when(credit.submit(eq(101L), any(), eq(new BigDecimal("500.50")), eq(12))).thenReturn(reference);
        assertThat(send("/confirm")).contains("no request");
        assertThat(send("/credit")).contains("amount");
        assertThat(send("500.50")).contains("duration");
        assertThat(send("12")).contains("500.50 over 12 months");
        assertThat(send("yes")).contains("/confirm");
        verify(credit, never()).submit(any(Long.class), any(), any(), any(Integer.class));
        assertThat(send("/confirm")).contains(reference.toString());
        assertThat(send("/confirm")).contains(reference.toString());
        verify(credit).submit(eq(101L), any(), eq(new BigDecimal("500.50")), eq(12));
    }

    @Test
    void cancellationPreventsSubmissionAndRetryKeepsTheSameSubmissionId() {
        when(credit.linked(101)).thenReturn(true);
        send("/credit");
        send("100");
        send("8");
        assertThat(send("/cancel")).contains("Draft cleared");
        assertThat(send("/confirm")).contains("no request");
        verify(credit, never()).submit(any(Long.class), any(), any(), any(Integer.class));

        send("/credit");
        send("100");
        send("8");
        UUID reference = UUID.randomUUID();
        when(credit.submit(eq(101L), any(), eq(new BigDecimal("100")), eq(8)))
                .thenThrow(new IllegalStateException())
                .thenReturn(reference);
        assertThat(send("/confirm")).contains("Try the same command");
        assertThat(send("/confirm")).contains(reference.toString());
        ArgumentCaptor<UUID> submission = ArgumentCaptor.forClass(UUID.class);
        verify(credit, times(2)).submit(eq(101L), submission.capture(), eq(new BigDecimal("100")), eq(8));
        assertThat(submission.getAllValues()).containsOnly(submission.getValue());
    }

    private String send(String text) {
        return conversation.reply(101L, "telegram_client", text);
    }
}
