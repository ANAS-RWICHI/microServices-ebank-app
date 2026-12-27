package org.example.ebankservice;

import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.oauth2.jwt.Jwt;

@ConfigurationProperties("accounts")
public record AccountOwners(Map<String, Long> owners) {
    public Optional<Long> customerId(Jwt jwt) {
        return Optional.ofNullable(jwt.getClaimAsString("preferred_username")).map(owners::get);
    }
}
