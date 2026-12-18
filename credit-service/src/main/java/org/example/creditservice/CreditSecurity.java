package org.example.creditservice;

import jakarta.servlet.DispatcherType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class CreditSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain telegramMcp(HttpSecurity http, @Value("${credit.telegram.mcp-secret}") String secret) {
        byte[] expected = secret.getBytes(StandardCharsets.UTF_8);
        boolean configured = secret.matches("[A-Za-z0-9_-]{32,}");
        return http.securityMatcher("/mcp")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.opaqueToken(token -> token.introspector(value -> {
                    if (!configured || !MessageDigest.isEqual(expected, value.getBytes(StandardCharsets.UTF_8))) {
                        throw new BadOpaqueTokenException("Invalid Telegram service credential");
                    }
                    return new DefaultOAuth2AuthenticatedPrincipal("telegram-bot",
                            Map.of("sub", "telegram-bot"), List.of());
                })))
                .build();
    }

    @Bean
    SecurityFilterChain creditApi(HttpSecurity http) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(CreditSecurity::creditRoles);

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/credits").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/credits/telegram").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.POST, "/credits/telegram/link", "/credits/telegram/confirm").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/credits/mine", "/credits/mine/*").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/credits").hasRole("ADVISOR")
                        .requestMatchers(HttpMethod.POST, "/credits/*/decision").hasRole("ADVISOR")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }

    private static Collection<GrantedAuthority> creditRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .filter(role -> "CLIENT".equals(role) || "ADVISOR".equals(role))
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }
}
