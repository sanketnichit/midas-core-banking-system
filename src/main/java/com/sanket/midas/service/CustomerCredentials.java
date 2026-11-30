package com.sanket.midas.service;

import com.sanket.midas.exception.AccountNotFoundException;
import com.sanket.midas.repository.AccountRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class CustomerCredentials {
    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final SecureRandom random = new SecureRandom();

    public CustomerCredentials(JdbcTemplate jdbc, AccountRepository accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    @Transactional
    public IssuedCredential issue(Long accountId) {
        if (!accounts.existsById(accountId)) {
            throw new AccountNotFoundException("Account with ID " + accountId + " not found");
        }
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String token = "mc_" + Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        UUID id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime expiry = now.plusHours(24);
        jdbc.update("""
                insert into customer_credential (id, account_id, token_hash, issued_at, expires_at)
                values (?, ?, ?, ?, ?)
                """, id, accountId, hash(token), now, expiry);
        return new IssuedCredential(id, accountId, token, expiry.toInstant());
    }

    @Transactional
    public boolean revoke(UUID credentialId) {
        return jdbc.update("""
                update customer_credential set revoked_at = current_timestamp
                where id = ? and revoked_at is null
                """, credentialId) == 1;
    }

    @Transactional(readOnly = true)
    public Optional<Long> authenticate(String token) {
        if (token == null || !token.matches("mc_[A-Za-z0-9_-]{43}")) return Optional.empty();
        return jdbc.query("""
                select account_id from customer_credential
                where token_hash = ? and revoked_at is null and expires_at > current_timestamp
                """, (rs, n) -> rs.getLong("account_id"), hash(token)).stream().findFirst();
    }

    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public record IssuedCredential(UUID id, Long accountId, String token, Instant expiresAt) {}
}
