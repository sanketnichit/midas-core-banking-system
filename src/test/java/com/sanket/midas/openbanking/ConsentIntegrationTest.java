package com.sanket.midas.openbanking;

import com.sanket.midas.service.AccountService;
import com.sanket.midas.service.CustomerCredentials;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties="midas.security.operator-token=test-only-operator-token-0123456789")
class ConsentIntegrationTest {
    @LocalServerPort int port;
    @Autowired AccountService accounts;
    @Autowired CustomerCredentials credentials;
    @Autowired ConsentService consents;
    @Autowired JdbcTemplate jdbc;
    private final HttpClient http=HttpClient.newHttpClient();
    private final JsonMapper json=new JsonMapper();

    @Test
    void readTokenIsAccountScopedAndRevocable() throws Exception {
        Long a=open(),b=open();
        String owner=credentials.issue(a).token(),other=credentials.issue(b).token();
        var issued=call("POST","/api/customer/consents",owner,
                "{\"clientLabel\":\"Demo reader\",\"scope\":\"ACCOUNT_READ\"}",null,201);
        var value=json.readTree(issued.body());
        String token=value.get("token").asText(),id=value.get("consent").get("id").asText();
        var view=json.readTree(call("GET","/api/open-banking/account",token,null,null,200).body());
        assertEquals(a.longValue(),view.get("accountId").asLong());
        assertFalse(view.has("email")); assertFalse(view.has("name"));
        call("GET","/api/open-banking/transactions",token,null,null,200);
        call("GET","/api/customer/account",token,null,null,403);
        call("GET","/api/accounts/"+b,token,null,null,403);
        call("POST","/api/open-banking/payments",token,"{\"amount\":1}","test",403);
        call("DELETE","/api/customer/consents/"+id,other,null,null,404);
        call("DELETE","/api/customer/consents/"+id,owner,null,null,204);
        call("GET","/api/open-banking/account",token,null,null,401);
    }

    @Test
    void paymentConsentPermitsOnlyOneBoundedTransferAndSafeRetry() throws Exception {
        Long a=open(),b=open();
        var issued=consents.issue(a,"Demo payment","PAYMENT_INITIATE",b,new BigDecimal("10.00"));
        String token=issued.token();
        call("GET","/api/open-banking/account",token,null,null,403);
        call("POST","/api/open-banking/payments",token,"{\"amount\":11}","too-big",409);
        var first=call("POST","/api/open-banking/payments",token,"{\"amount\":7}","same-key",200);
        var replay=call("POST","/api/open-banking/payments",token,"{\"amount\":7.00}","same-key",200);
        assertEquals(json.readTree(first.body()).get("id"),json.readTree(replay.body()).get("id"));
        call("POST","/api/open-banking/payments",token,"{\"amount\":7}","new-key",409);
        call("POST","/api/open-banking/payments",token,"{\"amount\":6}","same-key",409);
        assertEquals(0,new BigDecimal("107").compareTo(accounts.getAccount(b).getBalance()));
        assertEquals(1,accounts.getTransactionHistory(b).size());
    }

    @Test
    void concurrentPaymentConsentCannotBeSpentTwice() throws Exception {
        Long a=open(),b=open();
        var grant=consents.issue(a,"Concurrency","PAYMENT_INITIATE",b,new BigDecimal("0.10"));
        var pool=Executors.newFixedThreadPool(2);
        try {
            var f=pool.submit(()->consents.pay(grant.consent().id(),"same",new BigDecimal("0.10")).getId());
            var g=pool.submit(()->consents.pay(grant.consent().id(),"same",new BigDecimal("0.10")).getId());
            assertEquals(f.get(20,TimeUnit.SECONDS),g.get(20,TimeUnit.SECONDS));
        } finally {pool.shutdownNow();}
        assertEquals(0,new BigDecimal("100.10").compareTo(accounts.getAccount(b).getBalance()));
    }

    @Test
    void optionalErasureRevokesConsentWithoutDeletingFinancialHistory() throws Exception {
        Long a=open(),b=open();
        var tx=accounts.transfer(a,b,new BigDecimal("0.10"),UUID.randomUUID().toString());
        var grant=consents.issue(a,"Privacy test","ACCOUNT_READ",null,null);
        String owner=credentials.issue(a).token();
        call("PUT","/api/customer/privacy/profile",owner,"{\"displayAlias\":\"Temporary alias\"}",null,200);
        call("DELETE","/api/customer/privacy/profile",owner,null,null,200);
        assertEquals(0,jdbc.queryForObject("select count(*) from optional_customer_profile where account_id=?",Integer.class,a));
        assertEquals(2,jdbc.queryForObject("select count(*) from privacy_audit where account_id=?",Integer.class,a));
        call("GET","/api/open-banking/account",grant.token(),null,null,401);
        assertEquals(tx.getId(),accounts.getTransactionHistory(a).get(0).getId());
        assertEquals(1,jdbc.queryForObject("select count(*) from ledger_entry where reference=?",Integer.class,"transaction:"+tx.getId()));
    }

    @Test
    void expiredConsentAndRawTokenStorage() throws Exception {
        var grant=consents.issue(open(),"Expiry test","ACCOUNT_READ",null,null);
        String hash=jdbc.queryForObject("select token_hash from access_consent where id=?",String.class,grant.consent().id());
        assertEquals(CustomerCredentials.hash(grant.token()),hash);
        jdbc.update("update access_consent set issued_at=clock_timestamp()-interval '2 hours',expires_at=clock_timestamp()-interval '1 hour' where id=?",grant.consent().id());
        call("GET","/api/open-banking/account",grant.token(),null,null,401);
    }

    private Long open(){return accounts.createAccount("Consent test",UUID.randomUUID()+"@example.com",new BigDecimal("100.00")).getId();}
    private HttpResponse<String> call(String method,String path,String token,String body,String key,int expected) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path))
                .header("Authorization","Bearer "+token)
                .method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body));
        if(body!=null)builder.header("Content-Type","application/json");
        if(key!=null)builder.header("Idempotency-Key",key);
        var response=http.send(builder.build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(expected,response.statusCode(),method+" "+path);
        return response;
    }
}
