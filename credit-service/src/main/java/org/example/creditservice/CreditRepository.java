package org.example.creditservice;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface CreditRepository extends JpaRepository<CreditRequest, UUID> {
    List<CreditRequest> findAllByOrderBySubmittedAtDesc();

    List<CreditRequest> findByClientSubjectOrderBySubmittedAtDesc(String clientSubject);

    Optional<CreditRequest> findByReferenceAndClientSubject(UUID reference, String clientSubject);

    Optional<CreditRequest> findByTelegramSubmissionIdAndClientSubject(UUID telegramSubmissionId, String clientSubject);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CreditRequest> findForDecisionByReference(UUID reference);
}
