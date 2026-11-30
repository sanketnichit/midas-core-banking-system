package com.sanket.midas.controller;

import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.service.AccountService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
public class TransactionPageController {
    private final AccountService accounts;
    private final BankTransactionRepository transactions;

    public TransactionPageController(AccountService accounts, BankTransactionRepository transactions) {
        this.accounts = accounts;
        this.transactions = transactions;
    }

    @GetMapping("/api/accounts/{id}/transactions/page")
    public TransactionPage operatorPage(@PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        accounts.getAccount(id);
        return load(id, page, size);
    }

    @GetMapping("/api/customer/transactions/page")
    public TransactionPage customerPage(@AuthenticationPrincipal Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return load(id, page, size);
    }

    private TransactionPage load(Long id, int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size");
        }
        var slice = transactions.findByAccountIdOrRecipientAccountIdOrderByCreatedAtDescIdDesc(
                id, id, PageRequest.of(page, size));
        return new TransactionPage(slice.getContent(), page, size, slice.hasNext());
    }

    public record TransactionPage(List<BankTransaction> items, int page, int size, boolean hasNext) {}
}
