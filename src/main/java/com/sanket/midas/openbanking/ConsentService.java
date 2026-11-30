package com.sanket.midas.openbanking;

import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.AccountNotFoundException;
import com.sanket.midas.exception.InvalidMoneyAmountException;
import com.sanket.midas.exception.InvalidIdempotencyKeyException;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.service.AccountService;
import com.sanket.midas.service.CustomerCredentials;
import com.sanket.midas.validation.MoneyAmounts;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ConsentService {
    private final JdbcTemplate jdbc;
    private final PrivacyMutationLock privacyLock;
    private final AccountRepository accounts;
    private final AccountService banking;
    private final BankTransactionRepository transactions;
    private final SecureRandom random = new SecureRandom();

    public ConsentService(JdbcTemplate jdbc, AccountRepository accounts, AccountService banking,
                          BankTransactionRepository transactions, PrivacyMutationLock privacyLock) {
        this.privacyLock=privacyLock;
        this.jdbc=jdbc; this.accounts=accounts; this.banking=banking; this.transactions=transactions;
    }

    public record Consent(UUID id,Long accountId,String clientLabel,String scope,
                          Instant expiresAt,Instant revokedAt,Long recipientId,BigDecimal paymentLimit) {}
    public record Issued(Consent consent,String token) {}
    public record AccountView(Long accountId,BigDecimal balance,String currency) {}
    public record History(List<BankTransaction> items,int page,boolean hasNext) {}

    @Transactional
    public Issued issue(Long accountId,String label,String scope,Long recipient,BigDecimal limit) {
        if(label==null||label.isBlank()||label.length()>100||label.codePoints().anyMatch(Character::isISOControl))
            throw new InvalidMoneyAmountException("Client label must be 1–100 non-control characters");
        if(!"ACCOUNT_READ".equals(scope)&&!"PAYMENT_INITIATE".equals(scope))
            throw new InvalidMoneyAmountException("Unsupported consent scope");
        if("ACCOUNT_READ".equals(scope)) {
            if(recipient!=null||limit!=null) throw new InvalidMoneyAmountException("Read consent cannot specify payment details");
        } else {
            MoneyAmounts.requirePositive(limit);
            if(recipient==null||accountId.equals(recipient)||!accounts.existsById(recipient))
                throw new InvalidMoneyAmountException("A distinct existing recipient is required");
        }
        privacyLock.acquire(accountId);
        UUID id=UUID.randomUUID();
        byte[] secret=new byte[32];random.nextBytes(secret);
        String token="ob_"+Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        jdbc.update("""
                insert into access_consent(id,account_id,client_label,scope,token_hash,expires_at,recipient_id,payment_limit)
                values (?,?,?,?,?,clock_timestamp()+interval '15 minutes',?,?)
                """,id,accountId,label.strip(),scope,CustomerCredentials.hash(token),recipient,limit);
        return new Issued(find(id,false).orElseThrow(),token);
    }

    @Transactional(readOnly=true)
    public List<Consent> list(Long accountId) {
        return jdbc.query("select * from access_consent where account_id=? order by issued_at desc limit 100",
                (rs,n)->map(rs),accountId);
    }

    @Transactional
    public void revoke(Long accountId,UUID id) {
        int changed=jdbc.update("""
                update access_consent set revoked_at=coalesce(revoked_at,clock_timestamp())
                where id=? and account_id=?
                """,id,accountId);
        if(changed==0) throw new AccountNotFoundException("Consent not found");
    }

    @Transactional(readOnly=true)
    public Optional<UUID> authenticate(String token) {
        if(token==null||!token.matches("ob_[A-Za-z0-9_-]{43}")) return Optional.empty();
        return jdbc.query("""
                select id from access_consent where token_hash=? and revoked_at is null and expires_at>clock_timestamp()
                """,(rs,n)->rs.getObject("id",UUID.class),CustomerCredentials.hash(token)).stream().findFirst();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public AccountView read(UUID id) {
        Consent c=active(id,"ACCOUNT_READ");
        var account=banking.getAccount(c.accountId());
        return new AccountView(account.getId(),account.getBalance(),"INR");
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public History history(UUID id,int page,int size) {
        Consent c=active(id,"ACCOUNT_READ");
        if(page<0||page>10000||size<1||size>100)
            throw new InvalidMoneyAmountException("Invalid page or size");
        var slice=transactions.findByAccountIdOrRecipientAccountIdOrderByCreatedAtDescIdDesc(
                c.accountId(),c.accountId(),PageRequest.of(page,size));
        return new History(slice.getContent(),page,slice.hasNext());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public BankTransaction pay(UUID id,String key,BigDecimal amount) {
        Consent c=active(id,"PAYMENT_INITIATE");
        MoneyAmounts.requirePositive(amount);
        if(key==null||!key.matches("[A-Za-z0-9._~-]{1,128}"))
            throw new InvalidIdempotencyKeyException("Invalid Idempotency-Key");
        if(amount.compareTo(c.paymentLimit())>0)
            throw new AccountConflictException("Payment exceeds consent limit");
        String hash=CustomerCredentials.hash(key);
        var prior=jdbc.query("select transaction_id,request_key_hash from consent_payment where consent_id=?",
                (rs,n)->new Used(rs.getLong("transaction_id"),rs.getString("request_key_hash")),id).stream().findFirst();
        if(prior.isPresent()) {
            var used=prior.get();
            BankTransaction tx=transactions.findById(used.transactionId()).orElseThrow();
            if(!used.hash().equals(hash)||tx.getAmount().compareTo(amount)!=0)
                throw new AccountConflictException("Payment consent already consumed");
            return tx;
        }
        BankTransaction tx=banking.transfer(c.accountId(),c.recipientId(),amount,
                "consent-"+CustomerCredentials.hash(id+":"+key));
        jdbc.update("insert into consent_payment(consent_id,transaction_id,request_key_hash) values (?,?,?)",
                id,tx.getId(),hash);
        return tx;
    }

    // Every use locks the consent row, so revocation and payment cannot race past each other.
    private Consent active(UUID id,String scope) {
        Consent c=jdbc.query("""
                select * from access_consent where id=? and revoked_at is null and expires_at>clock_timestamp() for update
                """,(rs,n)->map(rs),id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN,"Inactive consent"));
        if(!scope.equals(c.scope())) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Consent scope does not allow operation");
        return c;
    }
    private Optional<Consent> find(UUID id,boolean lock) {
        return jdbc.query("select * from access_consent where id=?"+(lock?" for update":""),(rs,n)->map(rs),id).stream().findFirst();
    }
    private static Consent map(java.sql.ResultSet rs) throws java.sql.SQLException {
        var revoked=rs.getTimestamp("revoked_at");
        return new Consent(rs.getObject("id",UUID.class),rs.getLong("account_id"),rs.getString("client_label"),
                rs.getString("scope"),rs.getTimestamp("expires_at").toInstant(),revoked==null?null:revoked.toInstant(),
                rs.getObject("recipient_id",Long.class),rs.getBigDecimal("payment_limit"));
    }
    private record Used(Long transactionId,String hash) {}
}
