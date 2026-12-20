package com.pm.auth;

import com.nimbusds.jose.jwk.RSAKey;
import jakarta.servlet.DispatcherType;
import java.io.IOException;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {
    @Bean
    RSAPublicKey publicKey(@Value("${app.jwt.public-key}") Resource file) throws IOException {
        try (var input = file.getInputStream()) {
            return RsaKeyConverters.x509().convert(input);
        }
    }

    @Bean
    JwtEncoder encoder(RSAPublicKey publicKey, @Value("${app.jwt.private-key}") Resource file) throws IOException {
        try (var input = file.getInputStream()) {
            var key = new RSAKey.Builder(publicKey).privateKey(RsaKeyConverters.pkcs8().convert(input)).build();
            return new NimbusJwtEncoder((selector, context) -> selector.select(new com.nimbusds.jose.jwk.JWKSet(key)));
        }
    }

    @Bean
    JwtDecoder decoder(RSAPublicKey publicKey, @Value("${app.jwt.issuer}") String issuer,
                       @Value("${app.jwt.audience}") String audience) {
        var decoder = NimbusJwtDecoder.withPublicKey(publicKey).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator(issuer), new JwtAudienceValidator(audience),
                new JwtClaimValidator<>("exp", java.util.Objects::nonNull)));
        return decoder;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        .requestMatchers("/auth/me", "/auth/validate").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .build();
    }
}
