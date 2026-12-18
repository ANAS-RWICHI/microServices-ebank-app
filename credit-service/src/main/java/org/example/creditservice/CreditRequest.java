package org.example.creditservice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(indexes = @Index(name = "idx_credit_client", columnList = "client_subject,submitted_at"))
class CreditRequest {
    @Id
    private UUID reference;
    @Column(name = "client_subject", nullable = false, updatable = false)
    private String clientSubject;
    @Column(nullable = false, updatable = false)
    private String clientUsername;
    @Column(nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal amount;
    @Column(nullable = false, updatable = false)
    private int durationMonths;
    @Column(unique = true, updatable = false)
    private UUID telegramSubmissionId;
    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CreditStatus status;
    @Column(length = 500)
    private String reason;
    private String advisorSubject;
    private Instant decidedAt;

    protected CreditRequest() {
    }

    CreditRequest(String clientSubject, String clientUsername, CreditSubmission submission, UUID telegramSubmissionId) {
        this.reference = UUID.randomUUID();
        this.clientSubject = clientSubject;
        this.clientUsername = clientUsername;
        this.amount = submission.amount();
        this.durationMonths = submission.durationMonths();
        this.telegramSubmissionId = telegramSubmissionId;
        this.submittedAt = Instant.now();
        this.status = CreditStatus.PENDING;
    }

    boolean isPending() {
        return status == CreditStatus.PENDING;
    }

    String clientSubject() {
        return clientSubject;
    }

    void decide(CreditStatus status, String reason, String advisorSubject) {
        this.status = status;
        this.reason = reason;
        this.advisorSubject = advisorSubject;
        this.decidedAt = Instant.now();
    }

    CreditView toView() {
        String channel = telegramSubmissionId == null ? "ANGULAR" : "TELEGRAM";
        return new CreditView(reference, clientUsername, amount, durationMonths, channel, submittedAt, status, reason, decidedAt);
    }
}
