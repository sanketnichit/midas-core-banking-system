package com.sanket.midas.controller;

import com.sanket.midas.service.LedgerService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ledger")
public class LedgerController {
    private final LedgerService ledger;

    public LedgerController(LedgerService ledger) {
        this.ledger = ledger;
    }

    @GetMapping("/accounts/{id}/reconciliation")
    public LedgerService.Reconciliation reconcile(@PathVariable Long id) {
        return ledger.reconcile(id);
    }
}
