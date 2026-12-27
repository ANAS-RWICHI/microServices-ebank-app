package org.example.ebankservice.Controllers;

import org.example.ebankservice.AccountOwners;
import org.example.ebankservice.Entities.BankAccount;
import org.example.ebankservice.services.EbankService;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class EbankRestController {
    private final EbankService ebankService;
    private final AccountOwners owners;

    public EbankRestController(EbankService ebankService, AccountOwners owners) {
        this.ebankService = ebankService;
        this.owners = owners;
    }

    @GetMapping("/accounts/mine")
    public List<BankAccount> myAccounts(JwtAuthenticationToken user) {
        return owners.customerId(user.getToken()).map(ebankService::accountsFor).orElseGet(List::of);
    }

    @GetMapping("/accounts")
    public List<BankAccount> getAllCustomerAccounts() {
        return ebankService.getAllCustomerAccounts();
    }
    @GetMapping("/accounts/{id}")
    public BankAccount getBankAccountById(@PathVariable String id, JwtAuthenticationToken user) {
        if (user.getAuthorities().stream().anyMatch(role -> "ROLE_ADVISOR".equals(role.getAuthority()))) {
            return ebankService.findBankAccountById(id);
        }
        return owners.customerId(user.getToken()).map(customerId -> ebankService.accountFor(id, customerId))
                .orElseThrow(EbankService::notFound);
    }

    @GetMapping("/accounts/customer/{customerId}")
    public List<BankAccount> getCustomerAccounts(@PathVariable long customerId) {
        return ebankService.accountsFor(customerId);
    }
    @PostMapping("/accounts")
    public BankAccount saveBankAccount(BankAccount bankAccount) {
        return ebankService.saveBankAccount(bankAccount);
    }
}
