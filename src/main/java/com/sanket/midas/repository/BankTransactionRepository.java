package com.sanket.midas.repository;

import com.sanket.midas.entity.BankTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

import java.util.List;

public interface BankTransactionRepository
        extends JpaRepository<BankTransaction, Long> {

    Optional<BankTransaction> findByReversalOfId(Long originalId);

    Optional<BankTransaction> findByIdempotencyKey(String idempotencyKey);

    // PostgreSQL transaction-scoped lock; hash collisions only serialize unrelated requests.
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))", nativeQuery = true)
    int lockTransferKey(@Param("key") String key);

    Slice<BankTransaction> findByAccountIdOrRecipientAccountIdOrderByCreatedAtDescIdDesc(
            Long accountId, Long recipientAccountId, Pageable pageable);

    List<BankTransaction> findByAccountIdOrRecipientAccountIdOrderByCreatedAtDesc(
            Long accountId,
            Long recipientAccountId
    );
}