package com.sanket.midas.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class SystemReconciliationService {
    private final JdbcTemplate jdbc;

    public SystemReconciliationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary reconcile() {
        // One snapshot covers account balances, baselines and every posted journal side.
        // Each journal entry contributes one positive credit and one negative debit.
        return jdbc.queryForObject("""
                with sides as (
                    select credit_account as code, amount as net from ledger_entry
                    union all
                    select debit_account as code, -amount as net from ledger_entry
                ), totals as (
                    select code, sum(net) as net from sides group by code
                ), compared as (
                    select a.id, a.balance, coalesce(t.net, 0) as ledger_balance,
                        exists(select 1 from ledger_entry e where e.reference = 'opening:' || a.id) as initialized
                    from account a
                    left join totals t on t.code = 'CUSTOMER:' || a.id
                ), summary as (
                    select count(*) as account_count,
                        count(*) filter (where not initialized) as uninitialized,
                        count(*) filter (where initialized and balance <> ledger_balance) as mismatches,
                        coalesce(sum(balance) filter (where initialized), 0) as stored,
                        coalesce(sum(ledger_balance) filter (where initialized), 0) as journal
                    from compared
                ), orphan_sides as (
                    select count(*) as orphan_count from totals t
                    where t.code like 'CUSTOMER:%'
                      and not exists (select 1 from account a where t.code = 'CUSTOMER:' || a.id)
                )
                select summary.*, orphan_count,
                    (select count(*) from ledger_entry) as entry_count,
                    (select coalesce(sum(net), 0) from sides) as net
                from summary cross join orphan_sides
                """, (rs, n) -> {
            long missing = rs.getLong("uninitialized");
            long mismatch = rs.getLong("mismatches");
            long orphans = rs.getLong("orphan_count");
            BigDecimal net = rs.getBigDecimal("net");
            String status = mismatch != 0 || orphans != 0 || net.signum() != 0 ? "MISMATCH"
                    : missing != 0 ? "INCOMPLETE" : "MATCH";
            return new Summary(rs.getLong("account_count"), missing, mismatch, orphans,
                    rs.getLong("entry_count"), rs.getBigDecimal("stored"),
                    rs.getBigDecimal("journal"), net, status);
        });
    }

    public record Summary(long accountCount, long uninitializedAccounts, long mismatchedAccounts,
                          long orphanCustomerCodes, long journalEntries, BigDecimal initializedStoredBalance,
                          BigDecimal initializedJournalBalance, BigDecimal netJournalAmount, String status) {}
}
