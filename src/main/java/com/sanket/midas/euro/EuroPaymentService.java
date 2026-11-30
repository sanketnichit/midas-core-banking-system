package com.sanket.midas.euro;

import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.AccountNotFoundException;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.exception.InvalidMoneyAmountException;
import com.sanket.midas.validation.MoneyAmounts;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class EuroPaymentService {
    private final JdbcTemplate jdbc;

    public EuroPaymentService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Account(String iban, String holder, BigDecimal balance, String currency) {}
    public record Verification(String result, String registeredName) {}
    public record Payment(UUID id, String debtorIban, String creditorIban, String instructedName,
                          BigDecimal amount, String currency, String verification,
                          boolean acknowledged, String status, Instant settledAt) {}
    public record Reconciliation(String iban, BigDecimal balance, BigDecimal journalBalance, String status) {}

    @Transactional
    public Account open(String rawIban, String holder, BigDecimal balance) {
        String iban = Iban.normalize(rawIban);
        String name = validateName(holder);
        MoneyAmounts.requireOpeningBalance(balance);
        jdbc.update("insert into euro_account(iban,holder,balance) values (?,?,?)", iban, name, balance);
        journal("opening:" + iban, "EUR_CASH", code(iban), balance);
        return new Account(iban, name, balance, "EUR");
    }

    @Transactional(readOnly = true)
    public Account account(String rawIban) {
        return find(Iban.normalize(rawIban), false).orElseThrow(() -> new AccountNotFoundException("Unknown EUR lab account"));
    }

    @Transactional(readOnly = true)
    public Verification verify(String rawIban, String name) {
        String iban = Iban.normalize(rawIban);
        String requested = validateName(name);
        return find(iban, false).map(a -> match(a.holder(), requested))
                .orElse(new Verification("NOT_POSSIBLE", null));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Payment settle(UUID id, String rawDebtor, String rawCreditor, String rawName,
                          BigDecimal amount, boolean acknowledged) {
        if (id == null) throw new InvalidMoneyAmountException("Payment ID is required");
        String debtor = Iban.normalize(rawDebtor);
        String creditor = Iban.normalize(rawCreditor);
        String name = validateName(rawName);
        MoneyAmounts.requirePositive(amount);
        if (debtor.equals(creditor)) throw new InvalidMoneyAmountException("Payment accounts must differ");
        jdbc.queryForObject("select 1 from pg_advisory_xact_lock(hashtextextended(?, 71))", Integer.class, id.toString());
        var previous = lookup(id);
        if (previous.isPresent()) {
            Payment p = previous.get();
            if (!p.debtorIban().equals(debtor) || !p.creditorIban().equals(creditor)
                    || !p.instructedName().equals(name) || p.amount().compareTo(amount) != 0
                    || p.acknowledged() != acknowledged) {
                throw new AccountConflictException("Payment ID already used with different instructions");
            }
            return p;
        }
        String first = debtor.compareTo(creditor) < 0 ? debtor : creditor;
        String second = first.equals(debtor) ? creditor : debtor;
        Account a = find(first, true).orElseThrow(() -> new AccountNotFoundException("Unknown EUR lab account"));
        Account b = find(second, true).orElseThrow(() -> new AccountNotFoundException("Unknown EUR lab account"));
        Account source = first.equals(debtor) ? a : b;
        Account target = first.equals(creditor) ? a : b;
        Verification verification = match(target.holder(), name);
        if (!"MATCH".equals(verification.result()) && !acknowledged)
            throw new AccountConflictException("Payee discrepancy: explicit acknowledgment required");
        if (source.balance().compareTo(amount) < 0) throw new InsufficientBalanceException("Insufficient EUR balance");
        jdbc.update("update euro_account set balance=balance-? where iban=?", amount, debtor);
        jdbc.update("update euro_account set balance=balance+? where iban=?", amount, creditor);
        jdbc.update("""
                insert into euro_payment(id,debtor,creditor,instructed_name,amount,verification,acknowledged)
                values (?,?,?,?,?,?,?)
                """, id, debtor, creditor, name, amount, verification.result(), acknowledged);
        journal("payment:" + id, code(debtor), code(creditor), amount);
        return lookup(id).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Payment payment(UUID id) {
        return lookup(id).orElseThrow(() -> new AccountNotFoundException("Unknown EUR lab payment"));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Reconciliation reconcile(String rawIban) {
        Account a = account(rawIban);
        BigDecimal total = jdbc.queryForObject("""
                select coalesce(sum(case when credit_code=? then amount else -amount end),0)
                from euro_journal where credit_code=? or debit_code=?
                """, BigDecimal.class, code(a.iban()), code(a.iban()), code(a.iban()));
        return new Reconciliation(a.iban(), a.balance(), total, a.balance().compareTo(total) == 0 ? "MATCH" : "MISMATCH");
    }

    private Optional<Account> find(String iban, boolean lock) {
        return jdbc.query("select iban,holder,balance from euro_account where iban=?" + (lock ? " for update" : ""),
                (rs,n) -> new Account(rs.getString("iban"),rs.getString("holder"),rs.getBigDecimal("balance"),"EUR"),
                iban).stream().findFirst();
    }

    private Optional<Payment> lookup(UUID id) {
        return jdbc.query("select * from euro_payment where id=?", (rs,n) ->
                new Payment(rs.getObject("id", UUID.class),rs.getString("debtor"),rs.getString("creditor"),
                        rs.getString("instructed_name"),rs.getBigDecimal("amount"),"EUR",
                        rs.getString("verification"),rs.getBoolean("acknowledged"),"SIMULATED_SETTLED",
                        rs.getTimestamp("settled_at").toInstant()), id).stream().findFirst();
    }

    private void journal(String ref, String debit, String credit, BigDecimal amount) {
        jdbc.update("insert into euro_journal(reference,debit_code,credit_code,amount) values (?,?,?,?)",
                ref,debit,credit,amount);
    }

    private static String code(String iban) { return "EUR:" + iban; }

    private static String validateName(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 140 || raw.codePoints().anyMatch(Character::isISOControl))
            throw new InvalidMoneyAmountException("Payee name must contain 1–140 non-control characters");
        return raw.strip();
    }

    private static String normalizeName(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).strip().replaceAll("\\s+", " ")
                .toUpperCase(Locale.ROOT);
    }

    static Verification match(String registered, String requested) {
        String a = normalizeName(registered), b = normalizeName(requested);
        if (a.equals(b)) return new Verification("MATCH", null);
        // Deliberately conservative demo heuristic: one substitution, minimum length five.
        if (a.length() >= 5 && a.length() == b.length()) {
            int differences = 0;
            for (int i=0;i<a.length();i++) if (a.charAt(i)!=b.charAt(i)) differences++;
            if (differences == 1) return new Verification("CLOSE_MATCH", registered);
        }
        return new Verification("NO_MATCH", null);
    }
}
