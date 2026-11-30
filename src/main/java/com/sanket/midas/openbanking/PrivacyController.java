package com.sanket.midas.openbanking;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customer/privacy")
public class PrivacyController {
    private final PrivacyService privacy;
    public PrivacyController(PrivacyService privacy){this.privacy=privacy;}
    @GetMapping("/profile")
    public PrivacyService.Profile get(@AuthenticationPrincipal Long account){return privacy.get(account);}
    @PutMapping("/profile")
    public PrivacyService.Profile put(@AuthenticationPrincipal Long account,@RequestBody PrivacyService.Profile profile){
        return privacy.put(account,profile.displayAlias());
    }
    @DeleteMapping("/profile")
    public PrivacyService.Erasure erase(@AuthenticationPrincipal Long account){return privacy.erase(account);}
}
