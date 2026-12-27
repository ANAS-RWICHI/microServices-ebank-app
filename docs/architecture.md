# Architecture du parcours de crédit

[Retour à la présentation du projet](../README.md)

Le client peut changer de canal sans changer d’identité bancaire. Angular transmet l’identité Keycloak à chaque requête. Le bot présente l’identifiant Telegram de l’expéditeur et le service de crédit retrouve l’identité Keycloak associée.

## Vue des services

```mermaid
flowchart LR
    Client["Client"] --> Angular["Angular · 4200"]
    Advisor["Conseiller"] --> Angular
    Angular <-->|"OpenID Connect avec PKCE"| Keycloak["Keycloak · 8090"]
    Angular -->|"REST avec JWT"| Gateway["Passerelle · 9999"]
    Gateway -.->|"Résolution des services"| Eureka["Eureka · 8761"]
    Gateway -->|"Demandes, décisions et association"| Credit["Crédit · 8059"]
    Gateway -->|"Notifications personnelles"| Notice["Notifications · 8060"]
    Gateway -->|"Comptes accessibles"| Bank["Comptes · 8057"]
    Bank -->|"OpenFeign"| Customers["Clients · 8088"]
    Client -->|"Conversation privée"| Telegram["API Telegram"]
    Bot["Bot Java"] <-->|"Lecture des messages et réponses"| Telegram
    Bot -->|"MCP authentifié"| Credit
    Credit -->|"Transaction unique"| CreditDb[("H2 · demandes et outbox")]
    Credit -->|"Clé = référence du crédit"| Kafka["Kafka · credit.events"]
    Kafka -->|"Groupe credit-notifications"| Notice
    Notice -->|"Clé primaire = eventId"| NoticeDb[("H2 · notifications")]
```

## Association du compte Telegram

```mermaid
sequenceDiagram
    actor Client
    participant Web as Angular
    participant API as Service de crédit
    participant Bot as Bot Telegram
    Client->>Web: Demander un lien depuis une session authentifiée
    Web->>API: POST /credits/telegram/link avec JWT via la passerelle
    API-->>Web: Lien privé valable dix minutes
    Client->>Bot: /start avec le code du lien
    Bot->>API: MCP claim_telegram_link
    API-->>Bot: Compte Telegram candidat enregistré
    Web->>API: GET /credits/telegram
    API-->>Web: Identité Telegram à vérifier
    Client->>Web: Confirmer le compte affiché
    Web->>API: POST /credits/telegram/confirm
    API-->>Web: Association confirmée
```

Le service conserve l’empreinte du code d’association. Le premier expéditeur qui présente le code devient le candidat. Seul le client qui a demandé le lien peut confirmer cette association depuis sa session Angular. Le bot ne reçoit jamais son mot de passe Keycloak.

## Dépôt, décision et notification

```mermaid
sequenceDiagram
    actor Client
    participant Web as Angular
    participant Bot as Bot Telegram
    participant API as Service de crédit
    participant DB as H2 crédit
    participant K as Kafka
    participant N as Notifications
    actor Conseiller
    alt Dépôt depuis Angular
        Client->>Web: Confirmer le montant et la durée
        Web->>API: POST /credits avec JWT
    else Dépôt depuis Telegram
        Client->>Bot: /credit puis montant et durée
        Bot-->>Client: Récapitulatif
        Client->>Bot: /confirm
        Bot->>API: MCP submit_telegram_credit
    end
    API->>DB: Enregistrer le crédit PENDING et son événement
    DB-->>API: Transaction validée
    alt Réponse au site
        API-->>Web: Référence et statut
    else Réponse au bot
        API-->>Bot: Référence
        Bot-->>Client: Référence de la demande
    end
    API->>K: CREDIT_SUBMITTED
    Conseiller->>Web: Décider avec un motif
    Web->>API: POST /credits/{reference}/decision
    API->>DB: Enregistrer la décision et son événement
    DB-->>API: Transaction validée
    API-->>Web: Dossier mis à jour
    API->>K: CREDIT_DECIDED
    K->>N: Consommer la décision
    N->>N: Enregistrer une fois par eventId
    Web->>N: GET /notifications avec le JWT du client
    N-->>Web: Notifications du propriétaire
    Client->>Bot: /status avec la référence
    Bot->>API: MCP get_telegram_credit_status
    API-->>Bot: Statut après vérification du propriétaire
    Bot-->>Client: Résultat
```

Les appels REST d’Angular passent par la passerelle. La publication Kafka est asynchrone. Le diagramme présente un ordre possible après chaque transaction. Le serveur peut répondre au client avant que la notification soit disponible.

## Garanties et limites

| Situation | Comportement attendu | Code |
|---|---|---|
| Annulation ou expiration avant confirmation | Le brouillon reste en mémoire au maximum dix minutes. Aucun crédit n’est créé. | [Conversation Telegram](../telegram-bot/src/main/java/org/example/telegrambot/CreditConversation.java) |
| Nouvelle tentative après une réponse perdue | Le même identifiant de dépôt permet de retrouver la référence déjà créée pour ce client. | [Service de crédit](../credit-service/src/main/java/org/example/creditservice/CreditService.java) |
| Deux décisions concurrentes | La lecture verrouille le dossier. Une décision déjà enregistrée entraîne un conflit HTTP 409. | [Accès aux demandes](../credit-service/src/main/java/org/example/creditservice/CreditRepository.java) |
| Kafka temporairement indisponible | La ligne reste dans l’outbox jusqu’à l’accusé de réception du courtier. | [Publication Kafka](../credit-service/src/main/java/org/example/creditservice/CreditEventPublisher.java) |
| Relecture de la même décision | La clé primaire de la table de notifications empêche un second enregistrement du même événement. | [Schéma SQL](../notification-service/src/main/resources/schema.sql) |

## API via la passerelle

Utiliser la base `http://localhost:9999` et un jeton d’accès Keycloak dans l’en-tête `Authorization: Bearer <jeton>`.

| Méthode | Chemin | Accès |
|---|---|---|
| POST | `/CREDIT-SERVICE/credits` | Client |
| GET | `/CREDIT-SERVICE/credits/mine` | Client, ses dossiers |
| GET | `/CREDIT-SERVICE/credits/mine/{reference}` | Client propriétaire |
| GET | `/CREDIT-SERVICE/credits` | Conseiller |
| POST | `/CREDIT-SERVICE/credits/{reference}/decision` | Conseiller |
| GET | `/CREDIT-SERVICE/credits/telegram` | Client, état de l’association |
| POST | `/CREDIT-SERVICE/credits/telegram/link` | Client, création du lien |
| POST | `/CREDIT-SERVICE/credits/telegram/confirm` | Client à l’origine du lien |
| GET | `/NOTIFICATION-SERVICE/notifications` | Client, ses notifications |
| GET | `/EBANK-SERVICE/accounts/mine` | Client, ses comptes |
| GET | `/EBANK-SERVICE/accounts` | Conseiller |
| GET | `/EBANK-SERVICE/accounts/{id}` | Client propriétaire ou conseiller |
| GET | `/EBANK-SERVICE/accounts/customer/{customerId}` | Conseiller |
| POST | `/EBANK-SERVICE/accounts` | Conseiller |

Le point d’entrée MCP du crédit est `http://localhost:8059/mcp`. Les [quatre outils](../credit-service/src/main/java/org/example/creditservice/TelegramCreditTools.java) servent à présenter le code d’association, vérifier si le lien est confirmé, transmettre un dépôt et consulter son statut.
