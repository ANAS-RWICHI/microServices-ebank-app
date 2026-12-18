package org.example.creditservice;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class TelegramLinkService {
    private final TelegramIdentityRepository identities;
    private final CreditService credits;
    private final EntityManager entityManager;
    private final String botUsername;
    private final boolean configured;
    private final SecureRandom random = new SecureRandom();

    TelegramLinkService(TelegramIdentityRepository identities, CreditService credits, EntityManager entityManager,
                        @Value("${credit.telegram.bot-username}") String botUsername,
                        @Value("${credit.telegram.mcp-secret}") String secret) {
        this.identities = identities;
        this.credits = credits;
        this.entityManager = entityManager;
        this.botUsername = botUsername;
        this.configured = botUsername.matches("[A-Za-z0-9_]{5,32}") && secret.matches("[A-Za-z0-9_-]{32,}");
    }

    @Transactional(readOnly = true)
    LinkState status(String subject) {
        return identities.findById(subject)
                .map(this::state)
                .orElseGet(() -> new LinkState(configured, false, null, null, null, null));
    }

    @Transactional
    LinkStart start(String subject, String username) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Telegram linking is unavailable.");
        }
        var existing = identities.findForUpdateByClientSubject(subject);
        TelegramIdentity identity = existing.orElseGet(() -> new TelegramIdentity(subject));
        if (identity.linkedId != null) {
            throw conflict("A Telegram account is already linked.");
        }

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        identity.clientUsername = username;
        identity.challengeHash = hash(challenge);
        identity.attempt = UUID.randomUUID();
        identity.expiresAt = Instant.now().plus(Duration.ofMinutes(10));
        identity.candidateId = null;
        identity.telegramUsername = null;
        try {
            if (existing.isEmpty()) {
                entityManager.persist(identity);
            }
            identities.flush();
        } catch (DataIntegrityViolationException exception) {
            throw conflict("Another linking attempt started. Refresh and try again.");
        }
        return new LinkStart("https://t.me/" + botUsername + "?start=" + challenge, identity.expiresAt);
    }

    @Transactional
    boolean claim(String challenge, long telegramId, String username) {
        if (!configured || telegramId <= 0 || challenge == null || !challenge.matches("[A-Za-z0-9_-]{43}")
                || identities.existsByLinkedId(telegramId)) {
            return false;
        }
        TelegramIdentity identity = identities.findForUpdateByChallengeHash(hash(challenge)).orElse(null);
        if (identity == null || !identity.activeAt(Instant.now()) || identity.linkedId != null) {
            return false;
        }
        if (identity.candidateId != null) {
            return identity.candidateId.equals(telegramId);
        }
        identity.candidateId = telegramId;
        if (username != null && username.matches("[A-Za-z0-9_]{1,32}")) {
            identity.telegramUsername = username;
        }
        return true;
    }

    @Transactional
    LinkState confirm(String subject, UUID attempt) {
        TelegramIdentity identity = identities.findForUpdateByClientSubject(subject)
                .orElseThrow(() -> conflict("Start a Telegram link first."));
        if (!Objects.equals(identity.attempt, attempt)) {
            throw conflict("This linking attempt was replaced. Refresh and check the Telegram account.");
        }
        if (identity.linkedId != null) {
            return state(identity);
        }
        if (!identity.activeAt(Instant.now()) || identity.candidateId == null) {
            throw conflict("Open the Telegram link and press Start before confirming.");
        }
        identity.linkedId = identity.candidateId;
        identity.candidateId = null;
        identity.challengeHash = null;
        identity.expiresAt = null;
        try {
            identities.flush();
        } catch (DataIntegrityViolationException exception) {
            throw conflict("That Telegram account is already linked to another E-Bank account.");
        }
        return state(identity);
    }

    @Transactional(readOnly = true)
    boolean linked(long telegramId) {
        return identities.existsByLinkedId(telegramId);
    }

    @Transactional(readOnly = true)
    String creditStatus(long telegramId, UUID reference) {
        return identities.findByLinkedId(telegramId)
                .flatMap(identity -> credits.findMine(reference, identity.clientSubject))
                .map(request -> request.status().name())
                .orElse("NOT_FOUND");
    }

    @Transactional
    UUID submit(long telegramId, UUID submissionId, CreditSubmission submission) {
        TelegramIdentity identity = identities.findForUpdateByLinkedId(telegramId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Link Telegram from Angular first."));
        return credits.submitTelegram(identity.clientSubject, identity.clientUsername, submission, submissionId).reference();
    }

    private LinkState state(TelegramIdentity identity) {
        boolean linked = identity.linkedId != null;
        boolean active = identity.activeAt(Instant.now());
        Long id = linked ? identity.linkedId : active ? identity.candidateId : null;
        return new LinkState(configured, linked, active ? identity.attempt : null,
                id == null ? null : id.toString(), id == null ? null : identity.telegramUsername,
                active ? identity.expiresAt : null);
    }

    private static String hash(String challenge) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(challenge.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    record LinkStart(String url, Instant expiresAt) {
    }

    record LinkState(boolean configured, boolean linked, UUID attempt, String telegramId, String username, Instant expiresAt) {
    }
}
