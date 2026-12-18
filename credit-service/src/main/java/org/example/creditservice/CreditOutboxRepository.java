package org.example.creditservice;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface CreditOutboxRepository extends JpaRepository<CreditOutbox, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CreditOutbox> findFirstByOrderByIdAsc();
}
