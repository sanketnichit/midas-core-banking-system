package com.sanket.midas.controller;

import com.sanket.midas.service.LedgerService;
import com.sanket.midas.service.SystemReconciliationService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ledger")
public class LedgerController {
    private final LedgerService ledger;

    private final SystemReconciliationService system;

    public LedgerController(LedgerService ledger, SystemReconciliationService system) {
        this.ledger = ledger;
        this.system = system;
    }

    @GetMapping("/reconciliation")
    public SystemReconciliationService.Summary reconcileSystem() {
        return system.reconcile();
    }

    @GetMapping("/accounts/{id}/reconciliation")
    public LedgerService.Reconciliation reconcile(@PathVariable Long id) {
        return ledger.reconcile(id);
    }
}
