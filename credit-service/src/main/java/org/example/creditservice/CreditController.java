package org.example.creditservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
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
    CreditView submit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Submission submission) {
        String username = Objects.requireNonNullElse(jwt.getClaimAsString("preferred_username"), jwt.getSubject());
        return service.submit(jwt.getSubject(), username, submission.amount(), submission.durationMonths());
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

    record Submission(
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull @Positive Integer durationMonths
    ) {
    }

    record Decision(@NotNull CreditStatus outcome, @NotBlank @Size(max = 500) String reason) {
    }
}
