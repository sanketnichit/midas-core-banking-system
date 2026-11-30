package com.sanket.midas;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class MidasCoreApplicationTests {

    private static final String TOKEN = "test-only-operator-token-0123456789";
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Test
    void contextLoads() {
    }

    @Test
    void protectsAccountAndRewardEndpoints() throws Exception {
        for (String path : new String[]{"/api/accounts", "/api/rewards/account/1"}) {
            assertEquals(401, get(path, null));
            assertEquals(401, get(path, "Bearer wrong-token"));
            assertEquals(401, get(path, "Basic dGVzdDp0ZXN0"));
        }
    }

    @Test
    void acceptsOperatorTokenWithoutCreatingSession() throws Exception {
        assertEquals(200, get("/api/accounts", "Bearer " + TOKEN));
        assertEquals(401, get("/api/accounts", null));
    }

    @Test
    void protectsMoneyMutationBeforeControllerValidation() throws Exception {
        assertEquals(401, invalidDeposit(null));
        assertEquals(400, invalidDeposit("Bearer " + TOKEN));
    }

    @Test
    void keepsLocalApiDocumentationAvailable() throws Exception {
        assertEquals(200, get("/v3/api-docs", null));
    }

    private int get(String path, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).GET();
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private int invalidDeposit(String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri("/api/accounts/1/deposit"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"amount\":-1}"));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }
}
