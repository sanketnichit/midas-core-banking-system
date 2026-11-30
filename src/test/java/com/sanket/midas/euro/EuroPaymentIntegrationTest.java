package com.sanket.midas.euro;

import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.exception.InvalidMoneyAmountException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class EuroPaymentIntegrationTest {
    @Autowired EuroPaymentService euro;
    @Autowired JdbcTemplate jdbc;

    @Test
    void settlesAndReplaysWithoutDuplicatingMoney() throws Exception {
        String a = open("Alice Demo"), b = open("Bruno Demo");
        UUID id = UUID.randomUUID();
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> euro.settle(id,a,b,"Bruno Demo",money("10"),false));
            var second = pool.submit(() -> euro.settle(id,a,b,"Bruno Demo",money("10"),false));
            assertEquals(first.get(20,TimeUnit.SECONDS),second.get(20,TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); }
        assertEquals("SIMULATED_SETTLED",euro.payment(id).status());
        balance(a,"90.00"); balance(b,"110.00");
        assertThrows(AccountConflictException.class, () -> euro.settle(id,a,b,"Bruno Demo",money("11"),false));
        assertEquals(1,jdbc.queryForObject("select count(*) from euro_journal where reference=?",Integer.class,"payment:"+id));
    }

    @Test
    void detectsNameDiscrepancyAndRequiresAcknowledgment() {
        String a=open("Alice Demo"),b=open("Bruno Demo");
        assertEquals("MATCH",euro.verify(b," bruno demo ").result());
        assertEquals("CLOSE_MATCH",euro.verify(b,"Bruna Demo").result());
        assertEquals("NO_MATCH",euro.verify(b,"Other Person").result());
        UUID id=UUID.randomUUID();
        assertThrows(AccountConflictException.class,()->euro.settle(id,a,b,"Bruna Demo",money("5"),false));
        balance(a,"100.00");balance(b,"100.00");
        var result=euro.settle(id,a,b,"Bruna Demo",money("5"),true);
        assertEquals("CLOSE_MATCH",result.verification());
        assertTrue(result.acknowledged());
        balance(a,"95.00");balance(b,"105.00");
    }

    @Test
    void insufficientFundsAndMalformedAmountsLeaveBalancesUnchanged() {
        String a=open("Alice Demo"),b=open("Bruno Demo");
        UUID id=UUID.randomUUID();
        assertThrows(InsufficientBalanceException.class,()->euro.settle(id,a,b,"Bruno Demo",money("101"),false));
        assertThrows(InvalidMoneyAmountException.class,()->euro.settle(id,a,b,"Bruno Demo",money("0.001"),false));
        assertEquals(0,jdbc.queryForObject("select count(*) from euro_payment where id=?",Integer.class,id));
        balance(a,"100.00");balance(b,"100.00");
    }

    @Test
    void journalRejectsMutation() {
        String a=open("Alice Demo");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update(
                "update euro_journal set amount=0 where reference=?","opening:"+a));
        balance(a,"100.00");
    }

    private String open(String name) {
        // Synthetic German-format account identifier, never sent to a real payment rail.
        String bban=String.format("00000000%010d",java.util.concurrent.ThreadLocalRandom.current().nextLong(10_000_000_000L));
        int check=98-new java.math.BigInteger(bban+"131400").mod(java.math.BigInteger.valueOf(97)).intValue();
        String iban="DE"+String.format("%02d",check)+bban;
        return euro.open(iban,name,money("100")).iban();
    }
    private void balance(String iban,String value) {
        var r=euro.reconcile(iban);
        assertEquals("MATCH",r.status());
        assertEquals(0,money(value).compareTo(r.balance()));
    }
    private static BigDecimal money(String value) { return new BigDecimal(value); }
}
