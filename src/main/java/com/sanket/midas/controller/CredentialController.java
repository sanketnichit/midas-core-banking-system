package com.sanket.midas.controller;

import com.sanket.midas.service.CustomerCredentials;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/operator/credentials")
public class CredentialController {
    private final CustomerCredentials credentials;

    public CredentialController(CustomerCredentials credentials) {
        this.credentials = credentials;
    }

    @PostMapping("/accounts/{accountId}")
    public ResponseEntity<CustomerCredentials.IssuedCredential> issue(@PathVariable Long accountId) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
                .body(credentials.issue(accountId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(@PathVariable UUID id) {
        return credentials.revoke(id) ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}
