package org.example.creditservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/credits/telegram")
class TelegramLinkController {
    private final TelegramLinkService links;

    TelegramLinkController(TelegramLinkService links) {
        this.links = links;
    }

    @GetMapping
    TelegramLinkService.LinkState status(@AuthenticationPrincipal Jwt jwt) {
        return links.status(jwt.getSubject());
    }

    @PostMapping("/link")
    TelegramLinkService.LinkStart start(@AuthenticationPrincipal Jwt jwt) {
        return links.start(jwt.getSubject(), CreditController.username(jwt));
    }

    @PostMapping("/confirm")
    TelegramLinkService.LinkState confirm(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Confirmation confirmation) {
        return links.confirm(jwt.getSubject(), confirmation.attempt());
    }

    record Confirmation(@NotNull UUID attempt) {
    }
}
