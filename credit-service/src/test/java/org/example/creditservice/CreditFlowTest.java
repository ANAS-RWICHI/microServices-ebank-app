package org.example.creditservice;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:credit-test",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "eureka.client.enabled=false",
        "credit.events.publish-enabled=false",
        "credit.telegram.bot-username=EbankDemoTestBot",
        "credit.telegram.mcp-secret=integration-test-telegram-mcp-secret"
})
@AutoConfigureMockMvc
class CreditFlowTest {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private CreditRepository credits;
    @Autowired
    private TelegramIdentityRepository identities;
    @Autowired
    private CreditOutboxRepository outbox;
    @LocalServerPort
    private int port;
    @Autowired
    private JsonMapper json;
    @MockitoBean
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        credits.deleteAll();
        identities.deleteAll();
        outbox.deleteAll();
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
        assertThat(outbox.findAll().stream().map(CreditOutbox::event))
                .allMatch(event -> event.reference().toString().equals(reference) && event.channel().equals("ANGULAR"))
                .extracting(CreditOutbox.Event::type)
                .containsExactlyInAnyOrder("CREDIT_SUBMITTED", "CREDIT_DECIDED");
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

    @Test
    void confirmsTelegramOwnershipAndSubmitsThroughAuthenticatedMcpOnlyOnce() throws Exception {
        mvc.perform(post("/mcp").header("Authorization", "Bearer client"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/credits/telegram/link").header("Authorization", "Bearer advisor"))
                .andExpect(status().isForbidden());

        var invite = mvc.perform(post("/credits/telegram/link").header("Authorization", "Bearer client"))
                .andExpect(status().isOk()).andReturn();
        String url = json.readTree(invite.getResponse().getContentAsString()).path("url").asString();
        String challenge = url.substring(url.indexOf("?start=") + 7);

        var transport = HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
                .endpoint("/mcp")
                .httpRequestCustomizer((request, method, uri, body, context) ->
                        request.header("Authorization", "Bearer integration-test-telegram-mcp-secret"))
                .build();
        try (McpSyncClient mcp = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).build()) {
            mcp.initialize();
            assertThat(tool(mcp, "claim_telegram_link", Map.of(
                    "challenge", challenge, "telegramId", 101, "username", "test_client"))).isEqualTo("claimed");
            assertThat(tool(mcp, "claim_telegram_link", Map.of(
                    "challenge", challenge, "telegramId", 202, "username", "other"))).isEqualTo("unavailable");
            assertThat(tool(mcp, "is_telegram_linked", Map.of("telegramId", 101))).isEqualTo("unlinked");
            assertThat(credits.count()).isZero();

            var candidate = mvc.perform(get("/credits/telegram").header("Authorization", "Bearer client"))
                    .andExpect(jsonPath("$.telegramId").value("101"))
                    .andExpect(jsonPath("$.username").value("test_client"))
                    .andReturn();
            String attempt = json.readTree(candidate.getResponse().getContentAsString()).path("attempt").asString();
            String confirm = "{\"attempt\":\"" + attempt + "\"}";
            mvc.perform(post("/credits/telegram/confirm").header("Authorization", "Bearer other-client")
                            .contentType(MediaType.APPLICATION_JSON).content(confirm))
                    .andExpect(status().isConflict());
            mvc.perform(post("/credits/telegram/confirm").header("Authorization", "Bearer client")
                            .contentType(MediaType.APPLICATION_JSON).content(confirm))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.linked").value(true));
            assertThat(tool(mcp, "is_telegram_linked", Map.of("telegramId", 101))).isEqualTo("linked");

            Map<String, Object> request = Map.of("telegramId", 101, "submissionId", UUID.randomUUID().toString(),
                    "amount", "2500.75", "durationMonths", 12);
            String reference = tool(mcp, "submit_telegram_credit", request);
            assertThat(tool(mcp, "submit_telegram_credit", request)).isEqualTo(reference);
            assertThat(credits.count()).isEqualTo(1);
            assertThat(outbox.findAll().stream().map(CreditOutbox::event))
                    .singleElement().satisfies(event -> {
                        assertThat(event.channel()).isEqualTo("TELEGRAM");
                        assertThat(event.reference()).hasToString(reference);
                    });
            assertThat(tool(mcp, "get_telegram_credit_status", Map.of("telegramId", 101, "reference", reference)))
                    .isEqualTo("PENDING");
            assertThat(tool(mcp, "get_telegram_credit_status", Map.of("telegramId", 202, "reference", reference)))
                    .isEqualTo("NOT_FOUND");
            mvc.perform(get("/credits/mine").header("Authorization", "Bearer client"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].reference").value(reference))
                    .andExpect(jsonPath("$[0].channel").value("TELEGRAM"))
                    .andExpect(jsonPath("$[0].status").value("PENDING"));
            mvc.perform(get("/credits/mine").header("Authorization", "Bearer other-client"))
                    .andExpect(jsonPath("$").isEmpty());
        }
    }

    private String tool(McpSyncClient client, String name, Map<String, Object> arguments) {
        var result = client.callTool(new CallToolRequest(name, arguments));
        assertThat(result.isError()).as("result of %s: %s", name, result.content()).isNotEqualTo(true);
        assertThat(result.content()).hasSize(1);
        return ((TextContent) result.content().getFirst()).text();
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
