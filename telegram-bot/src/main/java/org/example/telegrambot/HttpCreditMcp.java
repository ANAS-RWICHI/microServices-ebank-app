package org.example.telegrambot;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

final class HttpCreditMcp implements CreditMcp, AutoCloseable {
    private final String url;
    private final String secret;
    private McpSyncClient client;

    HttpCreditMcp(String url, String secret) {
        this.url = url;
        this.secret = secret;
    }

    void checkTools() {
        var names = connect().listTools().tools().stream().map(tool -> tool.name()).toList();
        if (!names.containsAll(java.util.List.of("claim_telegram_link", "is_telegram_linked",
                "submit_telegram_credit", "get_telegram_credit_status"))) {
            throw new IllegalStateException("Missing Telegram credit tools");
        }
    }

    private McpSyncClient connect() {
        if (client == null) {
            var transport = HttpClientStreamableHttpTransport.builder(url)
                    .endpoint("/mcp")
                    .connectTimeout(Duration.ofSeconds(4))
                    .httpRequestCustomizer((request, method, uri, body, context) ->
                            request.header("Authorization", "Bearer " + secret))
                    .build();
            client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(8)).build();
            client.initialize();
        }
        return client;
    }

    @Override
    public boolean claim(String challenge, long telegramId, String username) {
        return "claimed".equals(call("claim_telegram_link",
                Map.of("challenge", challenge, "telegramId", telegramId, "username", username)));
    }

    @Override
    public boolean linked(long telegramId) {
        return "linked".equals(call("is_telegram_linked", Map.of("telegramId", telegramId)));
    }

    @Override
    public UUID submit(long telegramId, UUID submissionId, BigDecimal amount, int durationMonths) {
        return UUID.fromString(call("submit_telegram_credit", Map.of(
                "telegramId", telegramId,
                "submissionId", submissionId.toString(),
                "amount", amount.toPlainString(),
                "durationMonths", durationMonths)));
    }

    @Override
    public String status(long telegramId, UUID reference) {
        return call("get_telegram_credit_status", Map.of("telegramId", telegramId, "reference", reference.toString()));
    }

    private String call(String tool, Map<String, Object> arguments) {
        try {
            var result = connect().callTool(CallToolRequest.builder(tool).arguments(arguments).build());
            if (!Boolean.TRUE.equals(result.isError()) && result.content().size() == 1
                    && result.content().getFirst() instanceof TextContent text) {
                return text.text();
            }
            throw new IllegalStateException("Credit tool did not complete.");
        } catch (RuntimeException exception) {
            close();
            throw new IllegalStateException("Credit service unavailable.");
        }
    }

    @Override
    public void close() {
        if (client != null) {
            try {
                client.close();
            } finally {
                client = null;
            }
        }
    }
}
