package com.sanket.midas.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class SchemaIntegrityIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AccountService accounts;

    @Test
    void bothVersionedMigrationsAreRecorded() {
        Integer count = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where success and version in ('1','2')",
                Integer.class);
        assertEquals(2, count);
    }

    @Test
    void rejectsNegativeBalancesAndOrphanTransactions() {
        Long id = open();
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("update account set balance = -1 where id = ?", id));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                insert into bank_transaction (type, amount, status, account_id, created_at)
                values ('DEPOSIT', 1.00, 'COMPLETED', -1, current_timestamp)
                """));
    }

    @Test
    void ledgerRejectsUpdatesAndDeletes() {
        String reference = "opening:" + open();
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("update ledger_entry set amount = 99 where reference = ?", reference));
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("delete from ledger_entry where reference = ?", reference));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from ledger_entry where reference = ?", Integer.class, reference));
    }

    private Long open() {
        return accounts.createAccount("Schema test", UUID.randomUUID() + "@example.com",
                new BigDecimal("10.00")).getId();
    }
}
