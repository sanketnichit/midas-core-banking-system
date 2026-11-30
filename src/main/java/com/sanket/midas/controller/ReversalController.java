package com.sanket.midas.controller;

import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.service.ReversalService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/operator/transactions")
public class ReversalController {
    private final ReversalService reversals;

    public ReversalController(ReversalService reversals) {
        this.reversals = reversals;
    }

    @PostMapping("/{id}/reversal")
    public BankTransaction reverse(@PathVariable Long id) {
        return reversals.reverse(id);
    }
}
