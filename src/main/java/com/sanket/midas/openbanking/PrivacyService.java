package com.sanket.midas.openbanking;

import com.sanket.midas.exception.InvalidMoneyAmountException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class PrivacyService {
    private final JdbcTemplate jdbc;
    private final PrivacyMutationLock privacyLock;
    public PrivacyService(JdbcTemplate jdbc, PrivacyMutationLock privacyLock){this.jdbc=jdbc;this.privacyLock=privacyLock;}
    public record Profile(String displayAlias){}
    public record Erasure(int optionalProfilesDeleted,int activeConsentsRevoked,String retainedRecords){}

    @Transactional
    public Profile put(Long account,String alias){
        if(alias==null||alias.isBlank()||alias.length()>80||alias.codePoints().anyMatch(Character::isISOControl))
            throw new InvalidMoneyAmountException("Alias must be 1–80 non-control characters");
        privacyLock.acquire(account);
        jdbc.update("""
                insert into optional_customer_profile(account_id,display_alias) values (?,?)
                on conflict(account_id) do update set display_alias=excluded.display_alias,updated_at=clock_timestamp()
                """,account,alias.strip());
        return new Profile(alias.strip());
    }
    @Transactional(readOnly=true)
    public Profile get(Long account){
        List<Profile> rows=jdbc.query("select display_alias from optional_customer_profile where account_id=?",
                (rs,n)->new Profile(rs.getString(1)),account);
        return rows.isEmpty()?new Profile(null):rows.get(0);
    }
    @Transactional
    public Erasure erase(Long account){
        privacyLock.acquire(account);
        int deleted=jdbc.update("delete from optional_customer_profile where account_id=?",account);
        int revoked=jdbc.update("""
                update access_consent set revoked_at=clock_timestamp() where account_id=?
                and revoked_at is null and expires_at>clock_timestamp()
                """,account);
        jdbc.update("insert into privacy_audit(account_id,action,affected_count) values (?,'PROFILE_ERASED',?)",account,deleted);
        jdbc.update("insert into privacy_audit(account_id,action,affected_count) values (?,'CONSENTS_REVOKED',?)",account,revoked);
        return new Erasure(deleted,revoked,"Core account identity, financial records and minimal audit metadata retained");
    }
}
