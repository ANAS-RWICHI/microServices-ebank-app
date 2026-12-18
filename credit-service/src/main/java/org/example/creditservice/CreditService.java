package org.example.creditservice;

import jakarta.validation.Validator;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class CreditService {
    private final CreditRepository credits;
    private final Validator validator;
    private final CreditOutboxRepository outbox;

    CreditService(CreditRepository credits, Validator validator, CreditOutboxRepository outbox) {
        this.credits = credits;
        this.validator = validator;
        this.outbox = outbox;
    }

    @Transactional
    CreditView submit(String clientSubject, String clientUsername, CreditSubmission submission) {
        return save(clientSubject, clientUsername, submission, null);
    }

    @Transactional
    CreditView submitTelegram(String clientSubject, String clientUsername, CreditSubmission submission, UUID submissionId) {
        return credits.findByTelegramSubmissionIdAndClientSubject(submissionId, clientSubject)
                .map(CreditRequest::toView)
                .orElseGet(() -> save(clientSubject, clientUsername, submission, submissionId));
    }

    private CreditView save(String clientSubject, String clientUsername, CreditSubmission submission, UUID telegramSubmissionId) {
        if (!validator.validate(submission).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a positive amount and whole number of months.");
        }
        CreditView created = credits.save(new CreditRequest(clientSubject, clientUsername, submission, telegramSubmissionId)).toView();
        recordEvent(created, clientSubject, "CREDIT_SUBMITTED", created.submittedAt());
        return created;
    }

    @Transactional(readOnly = true)
    List<CreditView> listMine(String clientSubject) {
        return credits.findByClientSubjectOrderBySubmittedAtDesc(clientSubject).stream()
                .map(CreditRequest::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    CreditView getMine(UUID reference, String clientSubject) {
        return findMine(reference, clientSubject).orElseThrow(CreditService::notFound);
    }

    @Transactional(readOnly = true)
    Optional<CreditView> findMine(UUID reference, String clientSubject) {
        return credits.findByReferenceAndClientSubject(reference, clientSubject).map(CreditRequest::toView);
    }

    @Transactional(readOnly = true)
    List<CreditView> listAll() {
        return credits.findAllByOrderBySubmittedAtDesc().stream().map(CreditRequest::toView).toList();
    }

    @Transactional
    CreditView decide(UUID reference, CreditStatus outcome, String reason, String advisorSubject) {
        if (outcome != CreditStatus.ACCEPTED && outcome != CreditStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose accepted or rejected.");
        }
        CreditRequest request = credits.findForDecisionByReference(reference)
                .orElseThrow(CreditService::notFound);
        if (!request.isPending()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request already has a decision.");
        }
        request.decide(outcome, reason.strip(), advisorSubject);
        CreditView decided = request.toView();
        recordEvent(decided, request.clientSubject(), "CREDIT_DECIDED", decided.decidedAt());
        return decided;
    }

    private void recordEvent(CreditView credit, String clientSubject, String type, Instant occurredAt) {
        outbox.save(new CreditOutbox(UUID.randomUUID(), credit.reference(), clientSubject,
                type, credit.channel(), credit.status().name(), occurredAt));
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Credit request not found.");
    }
}
