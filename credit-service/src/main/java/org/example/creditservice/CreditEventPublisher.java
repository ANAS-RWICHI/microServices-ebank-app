package org.example.creditservice;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "credit.events.publish-enabled", havingValue = "true")
class CreditEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(CreditEventPublisher.class);
    private final CreditOutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final TransactionTemplate transactions;
    private final String topic;

    CreditEventPublisher(CreditOutboxRepository outbox, KafkaTemplate<String, String> kafka, JsonMapper json,
                         TransactionTemplate transactions, @Value("${credit.events.topic}") String topic) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.json = json;
        this.transactions = transactions;
        this.topic = topic;
    }

    @Bean
    NewTopic creditEvents() {
        return TopicBuilder.name(topic).partitions(1).replicas(1).build();
    }

    @Scheduled(fixedDelay = 1000)
    void publish() {
        try {
            for (int count = 0; count < 30; count++) {
                if (!Boolean.TRUE.equals(transactions.execute(transaction -> publishNext()))) {
                    return;
                }
            }
        } catch (RuntimeException exception) {
            log.warn("Credit events remain queued for retry: {}", exception.getMessage());
        }
    }

    private boolean publishNext() {
        var next = outbox.findFirstByOrderByIdAsc();
        if (next.isEmpty()) {
            return false;
        }
        CreditOutbox row = next.get();
        var event = row.event();
        try {
            kafka.send(topic, event.reference().toString(), json.writeValueAsString(event)).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Kafka delivery interrupted", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IllegalStateException("Kafka did not acknowledge the event", exception);
        }
        outbox.delete(row);
        return true;
    }
}
