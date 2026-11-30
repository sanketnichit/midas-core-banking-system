package com.sanket.midas.openbanking;

import com.sanket.midas.entity.BankTransaction;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
public class ConsentController {
    private final ConsentService consents;
    public ConsentController(ConsentService consents){this.consents=consents;}
    public record Grant(String clientLabel,String scope,Long recipientId,BigDecimal paymentLimit){}
    public record Payment(BigDecimal amount){}

    @PostMapping("/api/customer/consents")
    public ResponseEntity<ConsentService.Issued> issue(@AuthenticationPrincipal Long account,@RequestBody Grant grant){
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(
                consents.issue(account,grant.clientLabel(),grant.scope(),grant.recipientId(),grant.paymentLimit()));
    }
    @GetMapping("/api/customer/consents")
    public List<ConsentService.Consent> list(@AuthenticationPrincipal Long account){return consents.list(account);}
    @DeleteMapping("/api/customer/consents/{id}")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal Long account,@PathVariable UUID id){
        consents.revoke(account,id);return ResponseEntity.noContent().build();
    }
    @GetMapping("/api/open-banking/account")
    public ConsentService.AccountView read(@AuthenticationPrincipal UUID id){return consents.read(id);}
    @GetMapping("/api/open-banking/transactions")
    public ConsentService.History history(@AuthenticationPrincipal UUID id,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){
        return consents.history(id,page,size);
    }
    @PostMapping("/api/open-banking/payments")
    public BankTransaction pay(@AuthenticationPrincipal UUID id,@RequestHeader("Idempotency-Key") String key,
                               @RequestBody Payment request){return consents.pay(id,key,request.amount());}
}
