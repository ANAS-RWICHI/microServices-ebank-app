package org.example.ebankservice.Repository;

import org.example.ebankservice.Entities.BankAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface bankAccountRepository extends JpaRepository<BankAccount, String> {
    List<BankAccount> findAllByCustomerId(long customerId);
    Optional<BankAccount> findByIdAndCustomerId(String id, long customerId);
}
