package org.example.ebankservice.services;


import org.example.ebankservice.Entities.BankAccount;
import org.example.ebankservice.Model.Customer;
import org.example.ebankservice.Repository.bankAccountRepository;
import org.example.ebankservice.feign.CustomerRestClient;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

@Service
public class EbankService {
    private final bankAccountRepository bankAccountRepository;
    private final CustomerRestClient customerRestClient;


    public EbankService(bankAccountRepository bankAccountRepository , CustomerRestClient customerRestClient) {
        this.bankAccountRepository = bankAccountRepository;
        this.customerRestClient = customerRestClient;
    }
    @McpTool(name = "get_all_customer_accounts",description = "Get all customer accounts from the database")
    public List<BankAccount> getAllCustomerAccounts() {
        return withCustomers(bankAccountRepository.findAll());
    }

    public List<BankAccount> accountsFor(long customerId) {
        return withCustomers(bankAccountRepository.findAllByCustomerId(customerId));
    }

    private List<BankAccount> withCustomers(List<BankAccount> accounts) {
        var customers = new HashMap<Long, Customer>();
        for (BankAccount account : accounts) {
            account.setCustomer(customers.computeIfAbsent(account.getCustomerId(), customerRestClient::getCustomerById));
        }
        return accounts;
    }

    public BankAccount accountFor(String id, long customerId) {
        return withCustomer(bankAccountRepository.findByIdAndCustomerId(id, customerId)
                .orElseThrow(EbankService::notFound));
    }

    public static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Bank account not found");
    }
    @McpTool(name = "find_bank_account_by_id",description = "Find a bank account by its ID")
    public BankAccount findBankAccountById(@McpToolParam(description = "the ID of the bank account to find") String id) {
        return withCustomer(bankAccountRepository.findById(id).orElseThrow(EbankService::notFound));
    }

    private BankAccount withCustomer(BankAccount account) {
        account.setCustomer(customerRestClient.getCustomerById(account.getCustomerId()));
        return account;
    }

    @McpTool(name = "save_bank_account",description = "Save a bank account to the database")
    public BankAccount saveBankAccount(@McpToolParam(description = "the bank account to save") BankAccount bankAccount) {
        bankAccount.setId(UUID.randomUUID().toString());
        bankAccount.setCreatedAt(new Date());
        return bankAccountRepository.save(bankAccount);
    }
}
