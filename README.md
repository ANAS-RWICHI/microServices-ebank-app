# E-Bank — Demandes de crédit depuis Angular et Telegram

Ce projet complète une application bancaire en microservices. Un client peut déposer une demande de crédit sur le site Angular ou dans une conversation privée avec un bot Telegram. Un conseiller examine le dossier et motive sa décision. Le client retrouve ensuite la réponse dans son espace personnel et peut interroger le bot avec la référence du dossier.

**Le point central du projet est l’identité du demandeur.** Une même personne peut utiliser deux interfaces, mais le service de crédit doit toujours savoir à quel client rattacher la demande. Nous avons donc centralisé la validation, l’attribution des références et les décisions dans un seul microservice.

[Schéma d’architecture détaillé](docs/architecture.md) · [Démonstration](#démonstration) · [Installation](#installation) · [Tests](#tests)

## Du dépôt à la décision

Prenons le cas de John, qui utilise le compte fictif `client-demo`. Il dépose une première demande sur le site, puis une seconde depuis Telegram. Le conseiller doit retrouver les deux dossiers dans la même file, chacun avec sa référence et son canal d’origine.

| Étape | Depuis Angular | Depuis Telegram |
|---|---|---|
| Identification | John se connecte avec Keycloak. | Depuis sa session Angular, John associe son compte Telegram et confirme son identité. |
| Saisie | Il renseigne le montant et la durée dans un formulaire. | Il envoie `/credit` et répond aux deux questions du bot. |
| Confirmation | Il relit le récapitulatif et clique sur **Confirm submission**. | Il envoie `/confirm` après le récapitulatif. La commande `/cancel` supprime le brouillon. |
| Enregistrement | Angular appelle l’API REST via la passerelle. | Le bot appelle l’outil MCP `submit_telegram_credit`. |
| Résultat | Le site affiche la référence et le statut `PENDING`. | Le bot renvoie la référence. La demande apparaît aussi dans **My requests**. |

Le [service de crédit](credit-service/src/main/java/org/example/creditservice/CreditService.java) contrôle le montant et la durée pour les deux canaux. Il attribue une référence unique à chaque demande. Un brouillon Telegram abandonné avant confirmation ne crée aucun dossier. Si la réponse du serveur se perd après confirmation, le bot réutilise l’identifiant du même dépôt pour éviter un doublon.

Le conseiller saisit un motif et choisit **Accept** ou **Reject**. La première décision est définitive. Le service refuse toute nouvelle décision sur le même dossier, même si deux conseillers l’avaient ouvert en même temps.

## Architecture et choix techniques

```mermaid
flowchart LR
    C["Client"] --> A["Angular"]
    D["Conseiller"] --> A
    A <-->|"OpenID Connect et PKCE"| K["Keycloak"]
    A -->|"JWT"| G["API Gateway"]
    G -.->|"Découverte"| E["Eureka"]
    G -->|"Dépôt, consultation et décision"| S["Service de crédit"]
    C -->|"Conversation privée"| T["Telegram"]
    T <--> B["Bot Java"]
    B -->|"Outils MCP authentifiés"| S
    S -->|"Demande et événement"| H[("H2 crédit")]
    S -->|"Après validation de la transaction"| Q["Kafka · credit.events"]
    Q -->|"Décisions"| N["Service de notifications"]
    N --> U[("H2 notifications")]
    G -->|"Notifications du client"| N
    G --> P["Service de comptes"]
    P -->|"OpenFeign"| F["Service clients"]
```

### Comment le service reconnaît-il le client ?

Angular utilise le flux OpenID Connect avec code d’autorisation et PKCE. Spring Security vérifie le jeton transmis par la passerelle. Pour les crédits, le serveur prend l’identité du propriétaire dans le champ `sub` du jeton Keycloak. Les règles d’accès sont appliquées [côté serveur](credit-service/src/main/java/org/example/creditservice/CreditSecurity.java).

Pour Telegram, Angular crée un lien privé valable dix minutes. Le bot identifie l’expéditeur à partir du message reçu de Telegram. Le client vérifie puis confirme le compte affiché dans Angular. Le service peut alors retrouver le propriétaire à partir de l’identifiant Telegram associé. Le bot s’authentifie auprès du serveur MCP avec un secret distinct du jeton BotFather.

### Pourquoi utiliser Kafka ?

Le client doit recevoir la décision même si le service de notifications est temporairement arrêté. Le service de crédit enregistre donc la demande et l’événement à publier dans une même transaction. Une tâche lit les événements enregistrés dans cette table d’attente, appelée *outbox*, puis les publie dans Kafka après validation de la transaction.

| Événement | Moment de publication | Utilisation |
|---|---|---|
| `CREDIT_SUBMITTED` | Après un dépôt confirmé sur Angular ou Telegram | Signale la création du dossier et son canal. |
| `CREDIT_DECIDED` | Après une acceptation ou un refus | Déclenche l’enregistrement de la notification du client. |

Les deux événements portent la **référence du crédit comme clé Kafka**. Chaque événement possède aussi un `eventId` unique. Le [consommateur](notification-service/src/main/java/org/example/notificationservice/CreditNotifications.java) utilise cet identifiant comme clé primaire. Ainsi, le rejeu d’une même décision ne crée qu’une notification.

### Tableau de bord du conseiller

Le [tableau de bord Angular](Angular-FrontEnd/src/app/credit/credit-dashboard.ts) regroupe les demandes des deux canaux. Le filtre porte sur la **date de dépôt**, avec les deux dates limites incluses. Il actualise les nombres de dossiers en attente, acceptés et refusés, ainsi que le délai moyen de décision.

Par exemple, si deux dossiers ont été traités en 4 et 10 minutes et qu’un troisième reste en attente, le délai moyen affiché est de **7 minutes**. Le dossier en attente ne participe pas à cette moyenne.

### Extension choisie — Suivi du crédit depuis Telegram

La commande `/status <référence>` appelle l’outil MCP `get_telegram_credit_status`. Le bot renvoie le statut uniquement si la demande appartient au client associé. Une référence inconnue et une référence appartenant à un autre client produisent la même réponse.

## Démonstration

Après le [démarrage des services](#installation), ouvrir [E-Bank](http://localhost:4200/credits). Les trois utilisateurs fictifs du [royaume Keycloak](keycloak/ebank-realm.json) partagent le mot de passe de démonstration `CreditDemo2026!`.

| Identifiant | Rôle | Ce que l’utilisateur peut vérifier |
|---|---|---|
| `client-demo` | Client | Ses demandes, ses notifications et les trois comptes de John. |
| `client-two` | Second client | Ses propres données et les trois comptes de Jane. |
| `advisor-demo` | Conseiller | Les demandes des deux canaux, les indicateurs et les neuf comptes de John, Jane et Alice. |

Dans **My accounts**, un client ne voit que ses comptes. Dans **Client accounts**, le conseiller peut chercher un client par nom, identifiant ou type de compte. La correspondance entre identifiants de démonstration et clients est définie dans [la configuration du service de comptes](ebank-service/src/main/resources/application.properties).

### Scénario de vérification

1. **Déposer depuis Angular.** Avec `client-demo`, saisir `3500.50` sur `12` mois. Relire, confirmer et conserver la première référence.
2. **Associer Telegram.** Cliquer sur **Link Telegram**, puis **Open Telegram** et **Start**. Si le navigateur ne lance pas la conversation, utiliser **Copy /start command** et envoyer la commande complète en privé au bot indiqué. Revenir dans Angular, vérifier l’identité affichée et cliquer sur **Confirm Telegram account**.
3. **Déposer depuis Telegram.** Envoyer successivement `/credit`, `4300`, `12` puis `/confirm`. Conserver la deuxième référence. Actualiser **My requests** et vérifier les deux canaux. Refaire un essai avec `/cancel` avant la confirmation et vérifier que le nombre de dossiers reste inchangé.
4. **Examiner les deux dossiers.** Avec `advisor-demo`, retrouver les deux références. Tester le filtre de dates, puis rétablir la période qui contient les dossiers. Arrêter uniquement `notification-service` et laisser Kafka actif.
5. **Traiter la demande Telegram.** Sélectionner **Decide**, saisir un motif et accepter ou refuser. Vérifier les indicateurs, puis consulter le statut et le motif avec `client-demo`. Envoyer `/status` suivi de la deuxième référence dans Telegram.
6. **Contrôler la reprise.** Redémarrer `notification-service` depuis son répertoire initial. Cliquer sur **Refresh notifications**. Rejouer le même événement selon la procédure ci-dessous et vérifier qu’une seule notification correspond à cette référence.
7. **Contrôler les accès.** Avec `client-two`, vérifier que le dossier et la notification de John sont absents. Les tests d’intégration vérifient aussi le refus des appels directs aux fonctions du conseiller.

### Captures de validation

Lors de la démonstration locale avec le bot connecté à Telegram, nous avons observé dans Kafka un dépôt `ANGULAR` et un dépôt `TELEGRAM`. Pour chacun, la clé du message correspondait à la référence du dossier. Ce contrôle permet de vérifier que les deux interfaces alimentent le même service de crédit.

Les captures ci-dessous reprennent les données fictives d’un même essai dans l’interface actuelle. La référence qui commence par `a973798c` permet de suivre la demande Telegram du dépôt à la décision.

#### Espace client

John retrouve ses deux demandes. Celle de 3 500,50 déposée sur le site est en attente. Celle de 4 800,25 déposée depuis Telegram a été acceptée. La notification reprend la référence du dossier.

![Espace client avec les deux demandes, le motif de la décision et le compte Telegram associé](docs/screenshots/client-credit.jpg)

#### Tableau de bord du conseiller

Le conseiller voit les deux dossiers de `client-demo` dans la même file. Les indicateurs affichent une demande acceptée et une en attente. Le bouton **Decide** reste disponible pour cette dernière.

![Tableau de bord du conseiller avec les indicateurs, les canaux de dépôt et la demande à traiter](docs/screenshots/advisor-dashboard.jpg)

La [conversation de test](docs/screenshots/telegram-status.jpg) montre la confirmation, la référence et le statut final. Cet essai utilisait un serveur de test de l’API Telegram.

## Installation

Prévoir **Java 21** avec `JAVA_HOME` configuré, **Docker Compose**, **Node.js 24** et **npm**. Le dépôt fournit le wrapper Maven. Les commandes ci-dessous partent de la racine du dépôt et utilisent PowerShell. Sous Linux ou macOS, utiliser `sh ./mvnw` à la racine et `sh ../mvnw` dans un module.

### 1. Préparer l’environnement

```powershell
docker compose up -d keycloak kafka
.\mvnw.cmd -f customer-service/pom.xml install -DskipTests
npm --prefix Angular-FrontEnd ci
```

Le fichier [compose.yaml](compose.yaml) démarre Keycloak sur le port `8090` et Kafka sur `9092`. Keycloak importe le royaume `ebank` au premier démarrage. L’installation Maven de `customer-service` prépare la dépendance locale du service de comptes.

### 2. Démarrer les services

Ouvrir un terminal par ligne. Pour une démonstration avec Telegram, utiliser le lanceur de la section suivante à la place de la ligne **Crédit seul**.

| Composant | Port | Commande |
|---|---:|---|
| Annuaire Eureka | 8761 | `.\mvnw.cmd -f discovery-service/pom.xml spring-boot:run` |
| Passerelle | 9999 | `.\mvnw.cmd -f gateway-service/pom.xml spring-boot:run` |
| Clients | 8088 | `.\mvnw.cmd -f customer-service/pom.xml spring-boot:run` |
| Comptes | 8057 | `.\mvnw.cmd -f ebank-service/pom.xml spring-boot:run` |
| Crédit seul | 8059 | `cd credit-service; ..\mvnw.cmd spring-boot:run` |
| Notifications | 8060 | `cd notification-service; ..\mvnw.cmd spring-boot:run` |
| Interface Angular | 4200 | `npm --prefix Angular-FrontEnd start` |

Attendre l’enregistrement des services dans [Eureka](http://localhost:8761) avant de se connecter. Les crédits et notifications sont conservés dans des bases H2 sur disque. Les comptes bancaires fictifs sont recréés en mémoire au démarrage du service de comptes.

### 3. Démarrer le crédit avec un bot Telegram

Créer un bot via [BotFather](https://t.me/BotFather) avec `/newbot`. Un seul processus doit interroger ce bot. Aucun webhook ne doit être actif. Les identifiants privés restent hors du dépôt.

**Sous Windows avec PowerShell 7.4 ou plus récent**, enregistrer le jeton une seule fois pour l’utilisateur Windows courant, puis compiler les deux modules et exécuter le [lanceur](Start-EbankTelegram.ps1).

```powershell
Read-Host "Jeton BotFather" -AsSecureString | ConvertFrom-SecureString | Set-Content "$env:LOCALAPPDATA\ebank-telegram-token.txt"
.\mvnw.cmd -f credit-service/pom.xml package
.\mvnw.cmd -f telegram-bot/pom.xml package
.\Start-EbankTelegram.ps1
```

Le lanceur vérifie le bot auprès de Telegram et crée un secret MCP partagé pour la session. Garder le terminal ouvert. Le journal `telegram-bot/target/bot.log` indique si les quatre outils MCP et la connexion Telegram sont disponibles. Aux démarrages suivants, seule la dernière commande est nécessaire si le code n’a pas changé.

<details>
<summary>Configuration manuelle sous Windows, Linux ou macOS</summary>

Définir les variables dans les configurations d’exécution des deux processus.

| Variable | Processus | Valeur |
|---|---|---|
| `TELEGRAM_BOT_USERNAME` | Service de crédit | Nom du bot sans `@` |
| `TELEGRAM_BOT_TOKEN` | Bot Java | Jeton délivré par BotFather |
| `TELEGRAM_MCP_SECRET` | Les deux | Même secret aléatoire d’au moins 32 caractères parmi les lettres, chiffres, `_` et `-` |
| `CREDIT_MCP_URL` | Bot Java | Par défaut `http://localhost:8059` |

Lancer le service de crédit depuis son répertoire, puis le bot depuis la racine avec `.\mvnw.cmd -f telegram-bot/pom.xml spring-boot:run` ou `sh ./mvnw -f telegram-bot/pom.xml spring-boot:run`. Conserver la connexion MCP en local ou utiliser HTTPS entre machines.

</details>

<details>
<summary>Assistant Discord et Gemini du projet initial</summary>

Le module `ebank-bot` est indépendant du parcours de crédit. Il utilise les outils MCP de `customer-service` pour les questions sur les clients. Les outils bancaires de `ebank-service` exigent une identité de conseiller. L’assistant partagé ne dispose pas de cette identité.

Pour lancer cet assistant, définir `GOOGLE_GENAI_API_KEY`, `MODEL` et `DISCORD_TOKEN` dans son environnement. Activer **Message Content Intent** dans le portail Discord. Démarrer `customer-service` puis exécuter `.\mvnw.cmd -f ebank-bot/pom.xml spring-boot:run`. Le point d’entrée REST est `http://localhost:8058/chat?query=list%20all%20customers`.

</details>

## Tests

Les **17 tests** exécutés pour cette version ont réussi, ainsi que la compilation de production Angular.

| Module | Tests réussis | Points vérifiés |
|---|---:|---|
| Crédit | 3 | Validation, rôles, décision définitive, association et dépôt par MCP |
| Bot Telegram | 2 | Confirmation explicite, annulation et nouvelle tentative |
| Notifications | 1 | Rejeu du même événement et accès limité au propriétaire |
| Comptes | 2 | Répertoire réservé au conseiller et séparation des clients |
| Angular | 9 | Navigation, formulaires, filtre, recherche par nom et commande privée Telegram |

Pour reproduire ces contrôles depuis la racine du dépôt, exécuter les commandes suivantes.

```powershell
.\mvnw.cmd -f credit-service/pom.xml test
.\mvnw.cmd -f telegram-bot/pom.xml test
.\mvnw.cmd -f notification-service/pom.xml test
.\mvnw.cmd -f ebank-service/pom.xml test
npm --prefix Angular-FrontEnd test -- --watch=false
npm --prefix Angular-FrontEnd run build
```

### Rejouer une décision Kafka

Le courtier local fonctionne en mode KRaft. Le service de crédit crée le sujet `credit.events` avec une partition. Le service de notifications utilise le groupe `credit-notifications`. Les deux services acceptent la variable `KAFKA_BOOTSTRAP_SERVERS` pour modifier l’adresse du courtier.

Dans PowerShell, depuis la racine du dépôt, saisir la référence du dossier déjà traité. Cette commande relit la décision et republie le même message avec sa clé et son `eventId` d’origine.

```powershell
$reference = Read-Host "Référence du crédit traité"
$event = docker compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:19092 --topic credit.events --from-beginning --timeout-ms 5000 --property print.key=true --property 'key.separator=|' |
  Where-Object { $_.StartsWith("$reference|") -and $_ -match 'CREDIT_DECIDED' } |
  Select-Object -First 1
if ($event) {
  $event | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:19092 --topic credit.events --property parse.key=true --property 'key.separator=|'
} else {
  Write-Warning "Aucune décision trouvée pour cette référence."
}
```

Après actualisation de la liste, le client doit toujours voir **une seule notification** pour cette décision. Le consommateur en ligne de commande termine sa lecture après cinq secondes sans nouveau message.
