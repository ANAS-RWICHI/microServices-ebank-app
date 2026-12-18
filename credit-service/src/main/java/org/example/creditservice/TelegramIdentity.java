package org.example.creditservice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;

@Entity
class TelegramIdentity {
    @Id
    String clientSubject;
    @Column(nullable = false)
    String clientUsername;
    @Column(unique = true, length = 64)
    String challengeHash;
    UUID attempt;
    Instant expiresAt;
    Long candidateId;
    String telegramUsername;
    @Column(unique = true)
    Long linkedId;

    protected TelegramIdentity() {
    }

    TelegramIdentity(String clientSubject) {
        this.clientSubject = clientSubject;
    }

    boolean activeAt(Instant now) {
        return expiresAt != null && expiresAt.isAfter(now);
    }
}
