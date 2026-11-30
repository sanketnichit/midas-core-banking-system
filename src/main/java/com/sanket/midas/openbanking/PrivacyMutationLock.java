package com.sanket.midas.openbanking;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PrivacyMutationLock {
    private final JdbcTemplate jdbc;
    public PrivacyMutationLock(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // Serialize issuing a grant, editing optional data and erasure per owner.
    // Separate hash seed from banking idempotency locks.
    @Transactional(propagation = Propagation.MANDATORY)
    public void acquire(Long accountId) {
        jdbc.queryForObject("select 1 from pg_advisory_xact_lock(hashtextextended(?, 82))",
                Integer.class, accountId.toString());
    }
}
