package com.sanket.midas.euro;

import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/operator/euro")
public class EuroPaymentController {
    private final EuroPaymentService service;
    public EuroPaymentController(EuroPaymentService service) { this.service=service; }

    public record OpenAccount(String iban,String holder,BigDecimal balance) {}
    public record Payee(String iban,String name) {}
    public record Instruction(UUID id,String debtorIban,String creditorIban,String creditorName,
                              BigDecimal amount,boolean acknowledgeDiscrepancy) {}

    @PostMapping("/accounts")
    public EuroPaymentService.Account open(@RequestBody OpenAccount request) {
        return service.open(request.iban(),request.holder(),request.balance());
    }

    @GetMapping("/accounts/{iban}")
    public EuroPaymentService.Account account(@PathVariable String iban) { return service.account(iban); }

    @PostMapping("/verification")
    public EuroPaymentService.Verification verify(@RequestBody Payee request) {
        return service.verify(request.iban(),request.name());
    }

    @PostMapping("/payments")
    public EuroPaymentService.Payment pay(@RequestBody Instruction request) {
        return service.settle(request.id(),request.debtorIban(),request.creditorIban(),request.creditorName(),
                request.amount(),request.acknowledgeDiscrepancy());
    }

    @PostMapping(value="/payments/xml", consumes="application/xml")
    public EuroPaymentService.Payment xml(@RequestBody String xml) { return pay(PaymentXml.parse(xml)); }

    @GetMapping("/payments/{id}")
    public EuroPaymentService.Payment payment(@PathVariable UUID id) { return service.payment(id); }

    @GetMapping("/accounts/{iban}/reconciliation")
    public EuroPaymentService.Reconciliation reconcile(@PathVariable String iban) { return service.reconcile(iban); }
}
