package org.example.creditservice;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class CreditService {
    private final CreditRepository credits;

    CreditService(CreditRepository credits) {
        this.credits = credits;
    }

    @Transactional
    CreditView submit(String clientSubject, String clientUsername, BigDecimal amount, int durationMonths) {
        return credits.save(new CreditRequest(clientSubject, clientUsername, amount, durationMonths)).toView();
    }

    @Transactional(readOnly = true)
    List<CreditView> listMine(String clientSubject) {
        return credits.findByClientSubjectOrderBySubmittedAtDesc(clientSubject).stream()
                .map(CreditRequest::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    CreditView getMine(UUID reference, String clientSubject) {
        return credits.findByReferenceAndClientSubject(reference, clientSubject)
                .orElseThrow(CreditService::notFound)
                .toView();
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
        return request.toView();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Credit request not found.");
    }
}
