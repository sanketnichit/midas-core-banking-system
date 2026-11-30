package com.sanket.midas.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Immutable
@Table(name = "ledger_entry", indexes = {
        @Index(name = "idx_ledger_debit", columnList = "debit_account"),
        @Index(name = "idx_ledger_credit", columnList = "credit_account")
})
public class LedgerEntry {
    @Id
    @Column(length = 100)
    private String reference;

    @Column(nullable = false, length = 32)
    private String kind;

    @Column(name = "debit_account", nullable = false, length = 64)
    private String debitAccount;

    @Column(name = "credit_account", nullable = false, length = 64)
    private String creditAccount;

    @Column(nullable = false, precision = 38, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    public LedgerEntry(String reference, String kind, String debitAccount,
                       String creditAccount, BigDecimal amount) {
        if (debitAccount.equals(creditAccount) || amount.signum() < 0 || amount.scale() > 2
                || (amount.signum() == 0 && !kind.equals("OPENING") && !kind.equals("LEGACY_BASELINE"))) {
            throw new IllegalArgumentException("Invalid balanced journal entry");
        }
        this.reference = reference;
        this.kind = kind;
        this.debitAccount = debitAccount;
        this.creditAccount = creditAccount;
        this.amount = amount;
        this.createdAt = Instant.now();
    }

    public String getReference() { return reference; }
    public String getKind() { return kind; }
    public String getDebitAccount() { return debitAccount; }
    public String getCreditAccount() { return creditAccount; }
    public BigDecimal getAmount() { return amount; }
    public Instant getCreatedAt() { return createdAt; }
}
