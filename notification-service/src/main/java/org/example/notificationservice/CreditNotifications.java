package org.example.notificationservice;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
class CreditNotifications {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    CreditNotifications(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @KafkaListener(topics = "${credit.events.topic}")
    void consumed(ConsumerRecord<String, String> record) {
        var event = json.readTree(record.value());
        if (!"CREDIT_DECIDED".equals(event.path("type").asString())) {
            return;
        }
        UUID reference = UUID.fromString(event.path("reference").asString());
        if (!reference.toString().equals(record.key())) {
            throw new IllegalArgumentException("Kafka key differs from the credit reference");
        }
        String status = event.path("status").asString();
        String owner = event.path("clientSubject").asString();
        if (!("ACCEPTED".equals(status) || "REJECTED".equals(status)) || owner.isBlank()) {
            throw new IllegalArgumentException("Invalid credit decision event");
        }
        UUID eventId = UUID.fromString(event.path("eventId").asString());
        OffsetDateTime decidedAt = Instant.parse(event.path("occurredAt").asString()).atOffset(ZoneOffset.UTC);
        try {
            jdbc.update("""
                    INSERT INTO credit_notification (event_id, reference, client_subject, status, decided_at)
                    VALUES (?, ?, ?, ?, ?)
                    """, eventId, reference, owner, status, decidedAt);
        } catch (DuplicateKeyException alreadyProcessed) {
            // The event ID is the primary key, including when Kafka replays a decision after a restart.
        }
    }

    List<Notification> forClient(String subject) {
        return jdbc.query("""
                SELECT event_id, reference, status, decided_at FROM credit_notification
                WHERE client_subject = ? ORDER BY decided_at DESC, event_id
                """, (row, index) -> new Notification(row.getObject("event_id", UUID.class),
                row.getObject("reference", UUID.class), row.getString("status"),
                row.getObject("decided_at", OffsetDateTime.class).toInstant()), subject);
    }

    record Notification(UUID eventId, UUID reference, String status, Instant decidedAt) {
    }
}
