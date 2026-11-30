package com.sanket.midas.controller;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.entity.Reward;
import com.sanket.midas.exception.InvalidIdempotencyKeyException;
import com.sanket.midas.repository.RewardRepository;
import com.sanket.midas.service.AccountService;
import com.sanket.midas.service.CustomerCredentials;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/customer")
public class CustomerController {
    private final AccountService accounts;
    private final RewardRepository rewards;

    public CustomerController(AccountService accounts, RewardRepository rewards) {
        this.accounts = accounts;
        this.rewards = rewards;
    }

    @GetMapping("/account")
    public Account account(@AuthenticationPrincipal Long accountId) {
        return accounts.getAccount(accountId);
    }

    @GetMapping("/transactions")
    public List<BankTransaction> history(@AuthenticationPrincipal Long accountId) {
        return accounts.getTransactionHistory(accountId);
    }

    @GetMapping("/rewards")
    public List<Reward> rewards(@AuthenticationPrincipal Long accountId) {
        return rewards.findByAccountIdOrderByCreatedAtDesc(accountId);
    }

    @PostMapping("/transfers")
    public BankTransaction transfer(@AuthenticationPrincipal Long accountId,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody CustomerTransfer request) {
        if (!key.matches("[A-Za-z0-9._~-]{1,128}")) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must contain 1–128 URL-safe characters");
        }
        String scopedKey = "customer-" + CustomerCredentials.hash(accountId + ":" + key);
        return accounts.transfer(accountId, request.recipientAccountId(), request.amount(), scopedKey);
    }

    public record CustomerTransfer(@NotNull @Positive Long recipientAccountId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 16, fraction = 2) BigDecimal amount) {}
}
