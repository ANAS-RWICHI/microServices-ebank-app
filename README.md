# eBank Microservices App

A small banking platform built with **Spring Boot 4 / Spring Cloud** microservices. It has an **Angular** frontend, a Telegram credit bot and a Gemini assistant for customer information over REST or Discord.

## Credit request demo

The final credit workflow supports Angular and Telegram submissions, server-side Keycloak roles, an advisor dashboard, and decision notifications delivered through Kafka. The selected extension is **credit status through Telegram**. [Architecture diagram](docs/architecture.md)

Start Docker Desktop and use JDK 21. From the repository root, run these commands in separate PowerShell terminals:

| Component | Command |
|---|---|
| Keycloak on port 8090 and Kafka on port 9092 | `docker compose up -d keycloak kafka` |
| Eureka on port 8761 | `.\mvnw.cmd -f discovery-service/pom.xml spring-boot:run` |
| Gateway on port 9999 | `.\mvnw.cmd -f gateway-service/pom.xml spring-boot:run` |
| Credit service on port 8059 | `cd credit-service` then `..\mvnw.cmd spring-boot:run` |
| Notification service on port 8060 | `cd notification-service` then `..\mvnw.cmd spring-boot:run` |
| Angular on port 4200 | `cd Angular-FrontEnd` then `npm ci` and `npm start` |

On macOS or Linux, use `./mvnw` from the root and `../mvnw` inside each service directory. Wait until `CREDIT-SERVICE` and `NOTIFICATION-SERVICE` appear in [Eureka](http://localhost:8761), then open [Credit requests](http://localhost:4200/credits). Start the Telegram worker as described below to exercise both submission channels.

Keycloak imports the `ebank` realm on first startup. These accounts are for the local demo and all use the password `CreditDemo2026!`.

| Username | Role |
|---|---|
| `client-demo` | Submit and view own credit requests |
| `client-two` | Second client to check ownership |
| `advisor-demo` | View and decide credit requests |

1. Sign in as `client-demo`, enter a positive amount and a whole number of months, review, and confirm. Copy the reference and verify the request is pending.
2. Sign out, then sign in as `advisor-demo`. Open the request, enter a reason, and accept or reject it. Submit another request to exercise the other decision.
3. Sign back in as `client-demo` and verify the final status and reason. Sign in as `client-two` and verify the request is absent.

Angular sends an access token from Keycloak to the existing gateway. The credit service validates the issuer and audience and uses the token subject as the client identity. It stores requests in a separate file-backed H2 database at `credit-service/data/credit.mv.db` when launched from the module directory.

| Method | Gateway path | Role |
|---|---|---|
| POST | `/CREDIT-SERVICE/credits` | Client |
| GET | `/CREDIT-SERVICE/credits/mine` | Client |
| GET | `/CREDIT-SERVICE/credits/mine/{reference}` | Client who owns the request |
| GET | `/CREDIT-SERVICE/credits` | Advisor |
| POST | `/CREDIT-SERVICE/credits/{reference}/decision` | Advisor |
| GET | `/NOTIFICATION-SERVICE/notifications` | Client who owns the notifications |

Run `./mvnw -f credit-service/pom.xml test` (or `.\mvnw.cmd` on Windows) to verify server-side role restrictions, ownership, validation, and decision persistence within the request lifecycle.

### Telegram credit requests

Create a bot with [BotFather](https://t.me/BotFather). The Telegram worker polls the Bot API, so it can run locally and needs no public callback URL. Keep only one poller running for the bot token. If the bot was previously configured with a webhook, remove the webhook before starting polling.

Set these environment variables in the run configurations for the two Java processes. Keep the token and secret out of Git.

| Variable | Processes | Value |
|---|---|---|
| `TELEGRAM_BOT_USERNAME` | Credit service | BotFather username without the leading `@` |
| `TELEGRAM_MCP_SECRET` | Credit service and Telegram worker | Same random URL-safe secret, at least 32 characters |
| `TELEGRAM_BOT_TOKEN` | Telegram worker | Token issued by BotFather |
| `CREDIT_MCP_URL` | Telegram worker | Optional credit-service base URL. Default `http://localhost:8059` |

To generate a local secret in PowerShell, run `[Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))` in PowerShell 7.

Restart the credit service with the variables set, then launch the Telegram worker from the root with `.\mvnw.cmd -f telegram-bot/pom.xml spring-boot:run` on Windows or `./mvnw -f telegram-bot/pom.xml spring-boot:run` on macOS or Linux. The existing Discord/Gemini bot is independent of this worker.

#### Windows shortcut with a locally encrypted BotFather token

In PowerShell 7.4 or newer, use this option instead of starting the credit service and Telegram worker separately. Leave the other demo services running. Set `JAVA_HOME` to JDK 21. Once per Windows user and machine, enter the token at the hidden prompt below. Repeat only when rotating the token.

```powershell
Read-Host "Telegram bot token" -AsSecureString | ConvertFrom-SecureString | Set-Content "$env:LOCALAPPDATA\ebank-telegram-token.txt"
```

From the repository root, package both modules before the first launch and after code changes. Start the pair with the last command on subsequent runs.

```powershell
.\mvnw.cmd -f credit-service/pom.xml package
.\mvnw.cmd -f telegram-bot/pom.xml package
.\Start-EbankTelegram.ps1
```

The launcher checks the bot username and webhook with Telegram, generates a fresh shared MCP secret and supplies the token only to the worker. Keep the session open. Check `telegram-bot/target/bot.log` for confirmation of the four MCP tools and Telegram polling. Check `telegram-bot/target/bot-error.log` for connection errors. Press Ctrl+C in the launcher to stop both processes.

#### Link a client and test both channels

1. Sign in to Angular as a client and select **Link Telegram**. Open the generated link in Telegram and press **Start** in the bot's private chat.
2. If **Start** does not work, select **Copy /start command** in Angular and send the full command privately to the bot shown there. A plain `/start` does not include your linking code. After reloading the page, use **Create a new link** if you need the command again. Return to Angular and wait a few seconds or select **Refresh Telegram link**. Check that the Telegram username or ID is yours, then select **Confirm Telegram account**. The link expires after ten minutes and only the first Telegram account to claim it can be confirmed.
3. In Telegram, send `/credit`, enter the amount and duration, review the summary, and send `/confirm`. The bot returns the reference. Refresh the Angular list and look for the request with channel **Telegram**.
4. Start another Telegram draft, enter an amount and duration, then send `/cancel` or leave the draft unconfirmed. Refresh Angular and verify no request was added.

Angular uses the client's Keycloak session for linking. The worker uses the separate MCP credential to claim the link and submit a confirmed request. The credit service resolves ownership from the Telegram user ID it previously linked to the Keycloak subject. The Angular and Telegram paths use the same credit service and database. Keep the direct MCP connection on localhost or use HTTPS when deploying it across hosts. Drafts expire after ten minutes and are cleared when the Telegram worker restarts. If a confirmed submission times out, repeat `/confirm` in the same draft to retry with the same submission ID.

Run `./mvnw -f telegram-bot/pom.xml test` (or `.\mvnw.cmd` on Windows) to check confirmation, cancellation, and retry behavior.

### Assignment verification with fictional data

1. Sign in as `client-demo` and submit a credit request from Angular. Link the same client to Telegram and submit a distinct request from the private chat. Both references should appear under **My requests**. Start another draft in the bot and cancel it before `/confirm`. Refresh Angular and confirm there are still two requests.
2. Sign in as `advisor-demo`. Confirm that the queue has both channels and that selecting a submission date updates the dashboard. A date outside the submissions should show zero requests and no average.
3. Stop only the notification service with Ctrl+C in its terminal. Keep Kafka running. Decide the Telegram request with a reason. The advisor dashboard should update immediately. Sign in as the client and check the decision, then restart the notification service from the same working directory. Use **Refresh notifications** and confirm that one notification appears with the Telegram reference.
4. Replay the original decision event below. Refresh the client notifications and confirm that the same decision appears once. Sign in as `client-two` to confirm that the request and notification are absent. The integration tests also verify that direct unauthorized requests are rejected and that an advisor cannot override a decision.
5. Send `/status <reference>` to the linked bot. It should return the current status. Using a reference owned by another client should return the same unavailable message as an unknown reference.

Kafka uses a single local broker in KRaft mode and a durable volume. The credit service creates `credit.events` with one partition and keys events by credit reference. It saves events in an outbox with the credit change and publishes after commit. The notification service uses the `credit-notifications` consumer group and stores event IDs in its own database. The local broker default is `localhost:9092`. Set `KAFKA_BOOTSTRAP_SERVERS` in both Java processes to use a different broker.

From the repository root in PowerShell, substitute the Telegram request reference and replay its original decision event with the same key and event ID:

```powershell
$reference = 'PASTE-TELEGRAM-REQUEST-REFERENCE'
$event = docker compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:19092 --topic credit.events --from-beginning --timeout-ms 5000 --property print.key=true --property 'key.separator=|' |
  Where-Object { $_.StartsWith("$reference|") -and $_ -match 'CREDIT_DECIDED' } |
  Select-Object -First 1
if ($event) {
  $event | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:19092 --topic credit.events --property parse.key=true --property 'key.separator=|'
}
```

The consumer CLI stops after its read timeout. Run the three Java test suites with the root Maven wrapper and the `pom.xml` files in `credit-service`, `notification-service`, and `telegram-bot`. Run `npm run build` inside `Angular-FrontEnd` to verify the front end.

### Demo screenshots

The screenshots use fictional data. The Angular screens, authentication, credit service, MCP calls, and Kafka broker ran locally. The Telegram interaction used a local Bot API test server. A live Telegram session requires the BotFather configuration above.

| Advisor dashboard | Client requests and notification |
|---|---|
| ![Advisor dashboard showing one pending and one accepted request](docs/screenshots/advisor-dashboard.jpg) | ![Client requests and a single notification after event replay](docs/screenshots/client-credit.jpg) |

[Telegram test chat showing the resulting status](docs/screenshots/telegram-status.jpg)

## Architecture

```
                         ┌──────────────────────┐
                         │  discovery-service   │  Eureka registry :8761
                         └──────────▲───────────┘
                                    │ register / lookup
 ┌──────────────┐  HTTP  ┌──────────┴───────────┐        ┌──────────────────┐
 │   Angular    │───────▶│   gateway-service    │───────▶│  ebank-service   │ :8057
 │  :4200       │        │   :9999 (CORS)       │        │  accounts (H2)   │
 └──────────────┘        └──────────────────────┘        └───────┬──────────┘
                                                                 │ OpenFeign
                                                         ┌───────▼──────────┐
                                                         │ customer-service │ :8088
                                                         │  customers (H2)  │
                                                         └───────▲──────────┘
 ┌──────────────┐        ┌──────────────────────┐   MCP (streamable HTTP)
 │   Discord    │───────▶│      ebank-bot       │─────────────────┘
 │  / REST /chat│        │  :8058  Gemini agent │
 └──────────────┘        └──────────────────────┘
```

| Module | Port | Role |
|---|---|---|
| `discovery-service` | 8761 | Eureka server. All services register here. |
| `gateway-service` | 9999 | Spring Cloud Gateway with discovery-based routes and CORS for the Angular dev server |
| `customer-service` | 8088 | Customers CRUD (JPA + H2). Exposes MCP tools. |
| `ebank-service` | 8057 | Bank accounts (JPA + H2). Fetches each account's customer via OpenFeign. Exposes MCP tools. |
| `ebank-bot` | 8058 | Spring AI agent (Google Gemini) using customer-service MCP tools, served over REST and Discord |
| `Angular-FrontEnd` | 4200 | Angular 21 + Bootstrap 5 UI that lists accounts through the gateway |

## Tech stack

- **Backend:** Java 21, Spring Boot 4.1, Spring Cloud 2025.1 (Eureka, Gateway WebFlux, OpenFeign), Spring Data JPA, H2, Lombok, springdoc-openapi
- **AI:** Spring AI 2.0 (Google GenAI / Gemini, MCP server and client, chat memory)
- **Bot:** JDA + `spring-boot-starter-discord`
- **Frontend:** Angular 21, Bootstrap 5, Bootstrap Icons

## Prerequisites

- **JDK 21+**
- **Node.js** and npm (for the frontend)
- A **Google Gemini API key** (for `ebank-bot`)
- A **Discord bot token** (optional, only for the Discord integration)

No Maven install is needed: every module ships with the Maven wrapper (`mvnw`).

## Configuration

`ebank-bot` reads its secrets from environment variables. Never commit real values.

| Variable | Required | Description |
|---|---|---|
| `GOOGLE_GENAI_API_KEY` | yes | Gemini API key |
| `DISCORD_TOKEN` | yes | Discord bot token |
| `MODEL` | no | Gemini model (default `gemini-2.5-flash`) |

Set them in your IDE run configuration, or in an `ebank-bot/.env` file (loaded by `spring-dotenv`; `.env` is git-ignored):

```env
GOOGLE_GENAI_API_KEY=your-key
DISCORD_TOKEN=your-token
```

### Discord setup

1. In the [Discord Developer Portal](https://discord.com/developers/applications), open your app → **Bot** → turn on **Message Content Intent**.
2. Under **OAuth2 → URL Generator**, tick the `bot` scope plus the `View Channels`, `Send Messages` and `Read Message History` permissions. Then open the generated URL to add the bot to your server.

## Running locally

Start the services **in this order**, each in its own terminal (or from IntelliJ):

```bash
cd discovery-service && ./mvnw spring-boot:run
```

```bash
cd customer-service && ./mvnw spring-boot:run
```

`ebank-service` depends on the `customer-service` artifact, so install it once first:

```bash
cd customer-service && ./mvnw install -DskipTests
```

```bash
cd ebank-service && ./mvnw spring-boot:run
```

```bash
cd gateway-service && ./mvnw spring-boot:run
```

```bash
cd ebank-bot && ./mvnw spring-boot:run
```

Then start the frontend:

```bash
cd Angular-FrontEnd && npm install && npm start
```

Start Keycloak with `docker compose up -d keycloak` from the repository root. Sign in at <http://localhost:4200/credits> and select **My accounts** or **Client accounts**.

For the local demo, the account service maps the signed Keycloak username to a seeded customer using `accounts.owners` in its application properties. The demo login `client-demo` sees John’s three accounts and `client-two` sees Jane’s three. Unmapped clients see an empty list. The advisor can search all nine accounts by name, ID or type. Expand an account ID to read its full value. The in-memory bank accounts are regenerated on each account service restart.

The Eureka dashboard is at <http://localhost:8761>. Wait until `EBANK-SERVICE` and `CUSTOMER-SERVICE` show as registered before you call them through the gateway.

## API

### Through the gateway (`http://localhost:9999`)

Routes are generated from Eureka service IDs: `/{SERVICE-ID}/**`.

| Method | Path | Description |
|---|---|---|
| GET | `/CUSTOMER-SERVICE/customers` | List customers |
| GET | `/CUSTOMER-SERVICE/customers/{id}` | Get a customer |
| POST | `/CUSTOMER-SERVICE/customers` | Create a customer |
| GET | `/EBANK-SERVICE/accounts/mine` | Client’s own accounts |
| GET | `/EBANK-SERVICE/accounts` | Advisor directory with client names |
| GET | `/EBANK-SERVICE/accounts/{id}` | Account owner or advisor |
| GET | `/EBANK-SERVICE/accounts/customer/{customerId}` | Advisor lookup by customer |
| POST | `/EBANK-SERVICE/accounts` | Advisor only |

The account service exposes Swagger UI at `/swagger-ui.html`. Its H2 console is disabled.

### AI assistant (`http://localhost:8058`)

```bash
curl "http://localhost:8058/chat?query=list%20all%20customers"
```

In Discord, mention the bot or DM it, for example `@YourBot list customers`.

### MCP tools

Both services expose MCP at `/mcp`. Account tools require a Keycloak advisor token. The shared Discord and REST assistant has no advisor identity and connects only to the customer service. Telegram uses separate credit tools and credentials.

| Service | Tools |
|---|---|
| customer-service | `get_all_customers`, `find_customer_by_id`, `save_customer` |
| ebank-service | `get_all_customer_accounts`, `find_bank_account_by_id`, `save_bank_account` |

## Project structure

```
microServices-ebank-app/
├── discovery-service/   # Eureka server
├── gateway-service/     # Spring Cloud Gateway
├── customer-service/    # Customers + MCP server
├── ebank-service/       # Accounts + Feign client + MCP server
├── ebank-bot/           # Gemini agent, REST /chat, Discord bot
└── Angular-FrontEnd/    # Angular UI
```

## Notes

- Both services use **in-memory H2**, so their data resets on every restart. Sample data is seeded at startup by a `CommandLineRunner`.
- `ebank-bot` needs `customer-service` to be running when its MCP client connects at startup.
