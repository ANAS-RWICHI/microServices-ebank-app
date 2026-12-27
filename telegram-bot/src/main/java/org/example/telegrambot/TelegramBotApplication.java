package org.example.telegrambot;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class TelegramBotApplication {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = new JsonMapper();
    private final String apiUrl;
    private final CreditConversation conversation;

    private TelegramBotApplication(String apiUrl, CreditConversation conversation) {
        this.apiUrl = apiUrl;
        this.conversation = conversation;
    }

    public static void main(String[] args) throws InterruptedException {
        Map<String, String> env = System.getenv();
        String token = env.getOrDefault("TELEGRAM_BOT_TOKEN", "");
        String secret = env.getOrDefault("TELEGRAM_MCP_SECRET", "");
        if (!token.matches("[0-9]+:[A-Za-z0-9_-]+") || !secret.matches("[A-Za-z0-9_-]{32,}")) {
            throw new IllegalArgumentException("Set TELEGRAM_BOT_TOKEN and a URL-safe TELEGRAM_MCP_SECRET of at least 32 characters.");
        }
        String base = env.getOrDefault("TELEGRAM_API_BASE", "https://api.telegram.org");
        String creditUrl = env.getOrDefault("CREDIT_MCP_URL", "http://localhost:8059");
        try (HttpCreditMcp credit = new HttpCreditMcp(creditUrl, secret)) {
            try {
                credit.checkTools();
                System.out.println("Connected to MCP. All four Telegram credit tools are available.");
            } catch (RuntimeException unavailable) {
                credit.close();
                System.err.println("Could not verify credit tools. Will retry on the next credit command.");
            }
            new TelegramBotApplication(base + "/bot" + token, new CreditConversation(credit, Clock.systemUTC())).poll();
        }
    }

    private void poll() throws InterruptedException {
        long offset = 0;
        boolean connected = false;
        while (!Thread.currentThread().isInterrupted()) {
            try {
                var updates = request("getUpdates", Map.of(
                        "offset", offset, "timeout", connected ? 25 : 0, "allowed_updates", new String[]{"message"}));
                if (!connected) {
                    System.out.println("Telegram polling connected. Waiting for private messages.");
                    connected = true;
                }
                for (JsonNode update : updates) {
                    offset = update.path("update_id").asLong() + 1;
                    try {
                        handle(update.path("message"));
                    } catch (IOException | RuntimeException exception) {
                        System.err.println("Telegram reply was not delivered. The client can repeat the last command.");
                    }
                }
            } catch (IOException | RuntimeException exception) {
                connected = false;
                System.err.println("Telegram polling failed. Verify the bot token and that only one poller is running.");
                Thread.sleep(3000);
            }
        }
    }

    private void handle(JsonNode message) throws IOException, InterruptedException {
        JsonNode chat = message.path("chat");
        JsonNode sender = message.path("from");
        String text = message.path("text").asString("");
        long telegramId = sender.path("id").asLong(0);
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(10));
        if (!"private".equals(chat.path("type").asString()) || telegramId <= 0 || sender.path("is_bot").asBoolean()
                || text.isBlank() || message.path("date").asLong() < cutoff.getEpochSecond()) {
            return;
        }
        String reply = conversation.reply(telegramId, sender.path("username").asString(""), text);
        request("sendMessage", Map.of("chat_id", chat.path("id").asLong(), "text", reply, "protect_content", true));
        System.out.println("Telegram accepted a private chat reply.");
    }

    private JsonNode request(String method, Map<String, Object> body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/" + method))
                .timeout(Duration.ofSeconds(35))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Telegram HTTP status " + response.statusCode());
        }
        JsonNode result = json.readTree(response.body());
        if (!result.path("ok").asBoolean()) {
            throw new IOException("Telegram API request did not succeed.");
        }
        return result.path("result");
    }
}
