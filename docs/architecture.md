# E-Bank credit architecture

```mermaid
flowchart LR
    Client["Client"] --> Angular["Angular"]
    Advisor["Advisor"] --> Angular
    Angular <-->|"OIDC authorization code + PKCE"| Keycloak["Keycloak · ebank realm"]
    Angular -->|"Client/advisor JWT"| Gateway["API Gateway"]
    Gateway -->|"Credit, decisions and Telegram link APIs"| Credit["Credit service"]
    Gateway -->|"Client notification API"| Notice["Notification service"]
    Gateway -.->|"Discover services"| Eureka["Eureka"]
    Client -->|"Private chat and /confirm"| Telegram["Telegram Bot API"]
    Bot["Telegram worker"] <-->|"Poll updates and send replies"| Telegram
    Bot -->|"Authenticated MCP: link, submit, status"| Credit
    Credit -->|"Credit + outbox in one transaction"| CreditDb[("Credit H2 database")]
    Credit -->|"After commit: submitted / decided, keyed by reference"| Kafka["Kafka · credit.events"]
    Kafka -->|"Decision events"| Notice
    Notice -->|"Insert once by eventId"| NoticeDb[("Notification H2 database")]
```

## Submission and decision

- Angular asks the signed-in client to confirm the amount and duration before calling the credit API. The service assigns the reference and derives ownership from the Keycloak token subject.
- In Angular, the client starts a ten-minute link and confirms the Telegram identity shown after the bot receives `/start`. The worker collects a separate draft in private chat and invokes the submission MCP tool only after `/confirm`. The credit service resolves the verified Telegram ID back to the linked Keycloak subject. The bot gives the client the reference.
- Angular shows both channels to the advisor. The credit service authorizes the advisor role and records one final decision with a reason. The advisor dashboard measures submissions for the selected dates, with average elapsed time calculated from decided requests.
- Both submission channels and advisor decisions write events to the same transactional outbox. The publisher sends committed events to Kafka using the credit reference as the key. A retry can publish the same event ID again. The notification consumer saves each decision event ID once and acknowledges the Kafka record after the database write.
- The Telegram extension uses `/status <reference>` and an authenticated MCP tool that returns the status only when the linked identity owns that reference.
