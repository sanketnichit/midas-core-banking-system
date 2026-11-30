package com.sanket.midas.repository;

import com.sanket.midas.entity.LedgerEntry;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface LedgerRepository extends Repository<LedgerEntry, String> {
    boolean existsById(String reference);
    Optional<LedgerEntry> findById(String reference);

    @Query("select sum(e.amount) from LedgerEntry e where e.debitAccount = :account")
    BigDecimal totalDebits(@Param("account") String account);

    @Query("select sum(e.amount) from LedgerEntry e where e.creditAccount = :account")
    BigDecimal totalCredits(@Param("account") String account);
}
