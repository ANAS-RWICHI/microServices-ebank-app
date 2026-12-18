package org.example.notificationservice;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:notifications-test",
        "spring.kafka.listener.auto-startup=false",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class CreditNotificationsTest {
    @Autowired
    private CreditNotifications notifications;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @MockitoBean
    private JwtDecoder decoder;

    @Test
    void storesOnlyOneDecisionNotificationAndRestrictsItToTheOwner() throws Exception {
        token("client", "CLIENT");
        token("other", "CLIENT");
        token("advisor", "ADVISOR");
        UUID reference = UUID.randomUUID();
        String submitted = event(reference, "CREDIT_SUBMITTED", "PENDING");
        String decided = event(reference, "CREDIT_DECIDED", "ACCEPTED");
        notifications.consumed(new ConsumerRecord<>("credit.events", 0, 1, reference.toString(), submitted));
        notifications.consumed(new ConsumerRecord<>("credit.events", 0, 2, reference.toString(), decided));
        notifications.consumed(new ConsumerRecord<>("credit.events", 0, 3, reference.toString(), decided));

        mvc.perform(get("/notifications").header("Authorization", "Bearer client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reference").value(reference.toString()))
                .andExpect(jsonPath("$[0].status").value("ACCEPTED"));
        mvc.perform(get("/notifications").header("Authorization", "Bearer other"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/notifications").header("Authorization", "Bearer advisor"))
                .andExpect(status().isForbidden());
    }

    private String event(UUID reference, String type, String status) {
        return json.writeValueAsString(Map.of("eventId", UUID.randomUUID(), "reference", reference,
                "clientSubject", "client", "type", type, "status", status, "occurredAt", "2026-12-18T08:00:00Z"));
    }

    private void token(String subject, String role) {
        when(decoder.decode(subject)).thenReturn(Jwt.withTokenValue(subject).header("alg", "RS256").subject(subject)
                .claim("realm_access", Map.of("roles", List.of(role))).build());
    }
}
