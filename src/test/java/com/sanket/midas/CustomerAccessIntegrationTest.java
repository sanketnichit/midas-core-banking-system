package com.sanket.midas;

import com.sanket.midas.service.AccountService;
import com.sanket.midas.service.CustomerCredentials;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class CustomerAccessIntegrationTest {
    private static final String OPERATOR = "test-only-operator-token-0123456789";
    private final HttpClient http = HttpClient.newHttpClient();
    @LocalServerPort int port;
    @Autowired AccountService accounts;
    @Autowired CustomerCredentials credentials;
    @Autowired JdbcTemplate jdbc;

    @Test
    void customerOnlyAccessesOwnDataAndCannotUseOperatorRoutes() throws Exception {
        Long own = open();
        Long other = open();
        String token = credentials.issue(own).token();
        var response = request("GET", "/api/customer/account", token, null, null);
        assertEquals(200, response.statusCode());
        var json = new tools.jackson.databind.json.JsonMapper().readTree(response.body());
        assertEquals(own.longValue(), json.get("id").asLong());
        assertEquals(200, request("GET", "/api/customer/transactions", token, null, null).statusCode());
        assertEquals(200, request("GET", "/api/customer/rewards", token, null, null).statusCode());
        assertEquals(403, request("GET", "/api/accounts/" + other, token, null, null).statusCode());
        assertEquals(403, request("POST", "/api/operator/credentials/accounts/" + other, token, null, null).statusCode());
        assertEquals(403, request("GET", "/api/customer/account", OPERATOR, null, null).statusCode());
    }

    @Test
    void customerTransferUsesOwnAccountAndRetriesDoNotDoubleCredit() throws Exception {
        Long own = open();
        Long other = open();
        String token = credentials.issue(own).token();
        String body = "{\"recipientAccountId\":" + other + ",\"amount\":10.00}";
        String key = UUID.randomUUID().toString();
        var first = request("POST", "/api/customer/transfers", token, body, key);
        var retry = request("POST", "/api/customer/transfers", token, body, key);
        assertEquals(200, first.statusCode());
        assertEquals(200, retry.statusCode());
        var mapper = new tools.jackson.databind.json.JsonMapper();
        assertEquals(mapper.readTree(first.body()).get("id"), mapper.readTree(retry.body()).get("id"));
        assertEquals(0, accounts.getAccount(other).getBalance().compareTo(new BigDecimal("110.00")));
    }

    @Test
    void credentialsAreHashedAndRevocableAndExpire() throws Exception {
        Long account = open();
        var issued = credentials.issue(account);
        assertEquals(CustomerCredentials.hash(issued.token()), jdbc.queryForObject(
                "select token_hash from customer_credential where id = ?", String.class, issued.id()));
        assertTrue(credentials.revoke(issued.id()));
        assertEquals(401, request("GET", "/api/customer/account", issued.token(), null, null).statusCode());
        var expired = credentials.issue(account);
        jdbc.update("""
                update customer_credential set issued_at = current_timestamp - interval '2 hours',
                expires_at = current_timestamp - interval '1 hour' where id = ?
                """, expired.id());
        assertEquals(401, request("GET", "/api/customer/account", expired.token(), null, null).statusCode());
    }

    @Test
    void operationalEndpointsAreOperatorOnly() throws Exception {
        String customer = credentials.issue(open()).token();
        for (String path : new String[]{"/actuator/health", "/actuator/metrics", "/api/operator/operations/outbox"}) {
            assertEquals(401, request("GET", path, null, null, null).statusCode());
            assertEquals(403, request("GET", path, customer, null, null).statusCode());
            assertEquals(200, request("GET", path, OPERATOR, null, null).statusCode());
        }
    }

    private Long open() {
        return accounts.createAccount("Customer test", UUID.randomUUID() + "@example.com",
                new BigDecimal("100.00")).getId();
    }

    private HttpResponse<String> request(String method, String path, String token,
                                          String body, String key) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        if (key != null) builder.header("Idempotency-Key", key);
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
