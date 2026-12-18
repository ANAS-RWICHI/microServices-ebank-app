package org.example.creditservice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;

@Entity
class CreditOutbox {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private UUID eventId;
    @Column(nullable = false)
    private UUID reference;
    @Column(nullable = false)
    private String clientSubject;
    @Column(nullable = false)
    private String eventType;
    @Column(nullable = false)
    private String channel;
    @Column(nullable = false)
    private String status;
    @Column(nullable = false)
    private Instant occurredAt;

    protected CreditOutbox() {
    }

    CreditOutbox(UUID eventId, UUID reference, String clientSubject, String eventType,
                 String channel, String status, Instant occurredAt) {
        this.eventId = eventId;
        this.reference = reference;
        this.clientSubject = clientSubject;
        this.eventType = eventType;
        this.channel = channel;
        this.status = status;
        this.occurredAt = occurredAt;
    }

    Event event() {
        return new Event(eventId, reference, clientSubject, eventType, channel, status, occurredAt.toString());
    }

    record Event(UUID eventId, UUID reference, String clientSubject, String type,
                 String channel, String status, String occurredAt) {
    }
}
