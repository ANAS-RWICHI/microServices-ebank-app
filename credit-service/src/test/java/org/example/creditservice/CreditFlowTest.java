package org.example.creditservice;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:credit-test",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class CreditFlowTest {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private CreditRepository credits;
    @Autowired
    private JsonMapper json;
    @MockitoBean
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        credits.deleteAll();
        token("client", "CLIENT");
        token("other-client", "CLIENT");
        token("advisor", "ADVISOR");
    }

    @Test
    void enforcesOwnershipAndKeepsTheFirstDecision() throws Exception {
        mvc.perform(get("/credits/mine")).andExpect(status().isUnauthorized());
        var created = mvc.perform(post("/credits")
                        .header("Authorization", "Bearer client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 3500.50, "durationMonths": 12}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        String reference = json.readTree(created.getResponse().getContentAsString()).path("reference").asString();
        String decision = "/credits/" + reference + "/decision";

        mvc.perform(get("/credits/mine/" + reference).header("Authorization", "Bearer other-client"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/credits").header("Authorization", "Bearer client"))
                .andExpect(status().isForbidden());
        mvc.perform(post(decision).header("Authorization", "Bearer client"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/credits").header("Authorization", "Bearer advisor"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reference").value(reference));
        mvc.perform(post(decision).header("Authorization", "Bearer advisor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome": "ACCEPTED", "reason": " "}
                                """))
                .andExpect(status().isBadRequest());
        mvc.perform(post(decision).header("Authorization", "Bearer advisor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome": "REJECTED", "reason": "Incomplete application"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(post(decision).header("Authorization", "Bearer advisor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome": "ACCEPTED", "reason": "Reviewed"}
                                """))
                .andExpect(status().isConflict());
        mvc.perform(get("/credits/mine").header("Authorization", "Bearer client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].reason").value("Incomplete application"))
                .andExpect(jsonPath("$[0].decidedAt").isNotEmpty());
    }

    @Test
    void rejectsInvalidAmountsAndFractionalDurations() throws Exception {
        mvc.perform(post("/credits").header("Authorization", "Bearer client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 0, "durationMonths": 12}
                                """))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/credits").header("Authorization", "Bearer client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 10, "durationMonths": 2.5}
                                """))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/credits/mine").header("Authorization", "Bearer client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    private void token(String subject, String role) {
        when(decoder.decode(subject)).thenReturn(Jwt.withTokenValue(subject)
                .header("alg", "RS256")
                .subject(subject)
                .claim("preferred_username", subject)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .build());
    }
}
