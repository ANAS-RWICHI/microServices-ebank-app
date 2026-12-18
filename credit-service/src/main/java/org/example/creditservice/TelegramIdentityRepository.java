package org.example.creditservice;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface TelegramIdentityRepository extends JpaRepository<TelegramIdentity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TelegramIdentity> findForUpdateByClientSubject(String clientSubject);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TelegramIdentity> findForUpdateByChallengeHash(String challengeHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TelegramIdentity> findForUpdateByLinkedId(Long linkedId);

    boolean existsByLinkedId(Long linkedId);

    Optional<TelegramIdentity> findByLinkedId(Long linkedId);
}
