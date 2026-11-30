package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.Reward;
import com.sanket.midas.kafka.BankingEvent;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.RewardRepository;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

@Service
public class IncentiveService {

    private static final Logger log = LoggerFactory.getLogger(IncentiveService.class);

    private static final BigDecimal REWARD_RATE =
            new BigDecimal("0.01");

    private static final BigDecimal MAX_REWARD =
            new BigDecimal("100.00");

    private final RewardRepository rewardRepository;
    private final AccountRepository accountRepository;
    private final LedgerService ledger;

    public IncentiveService(
            RewardRepository rewardRepository,
            AccountRepository accountRepository, LedgerService ledger) {

        this.rewardRepository = rewardRepository;
        this.accountRepository = accountRepository;
        this.ledger = ledger;
    }

    @Transactional
    public void processEvent(BankingEvent event) {

        if (!"TRANSFER".equals(event.type())) {
            return;
        }

        if (!"COMPLETED".equals(event.status())) {
            return;
        }

        if (rewardRepository
                .findByTransactionId(event.transactionId())
                .isPresent()) {

            log.debug("Reward already exists for transaction {}", event.transactionId());

            return;
        }

        BigDecimal rewardAmount =
                event.amount()
                        .multiply(REWARD_RATE)
                        .setScale(2, RoundingMode.HALF_UP);

        if (rewardAmount.compareTo(MAX_REWARD) > 0) {
            rewardAmount = MAX_REWARD;
        }

        Account account =
                accountRepository.findLockedById(event.accountId())
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Account with ID "
                                                + event.accountId()
                                                + " not found"
                                )
                        );

        // Recheck after acquiring the same account lock used by transfers and cash operations.
        if (rewardRepository.findByTransactionId(event.transactionId()).isPresent()) return;
        ledger.initialize(account, false);
        account.setBalance(
                account.getBalance().add(rewardAmount)
        );

        accountRepository.save(account);

        Reward reward =
                new Reward(
                        event.transactionId(),
                        event.accountId(),
                        event.amount(),
                        rewardAmount,
                        "1% transfer reward, maximum ₹100",
                        LocalDateTime.now()
                );

        rewardRepository.save(reward);
        ledger.reward(reward);

        log.info("Reward credited for transaction {}", event.transactionId());
    }
}