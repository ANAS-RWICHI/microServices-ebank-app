package org.example.creditservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/credits")
class CreditController {
    private final CreditService service;

    CreditController(CreditService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CreditView submit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreditSubmission submission) {
        return service.submit(jwt.getSubject(), username(jwt), submission);
    }

    static String username(Jwt jwt) {
        return Objects.requireNonNullElse(jwt.getClaimAsString("preferred_username"), jwt.getSubject());
    }

    @GetMapping("/mine")
    List<CreditView> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.listMine(jwt.getSubject());
    }

    @GetMapping("/mine/{reference}")
    CreditView mine(@PathVariable UUID reference, @AuthenticationPrincipal Jwt jwt) {
        return service.getMine(reference, jwt.getSubject());
    }

    @GetMapping
    List<CreditView> all() {
        return service.listAll();
    }

    @PostMapping("/{reference}/decision")
    CreditView decide(@PathVariable UUID reference, @AuthenticationPrincipal Jwt jwt,
                      @Valid @RequestBody Decision decision) {
        return service.decide(reference, decision.outcome(), decision.reason(), jwt.getSubject());
    }

    record Decision(@NotNull CreditStatus outcome, @NotBlank @Size(max = 500) String reason) {
    }
}
