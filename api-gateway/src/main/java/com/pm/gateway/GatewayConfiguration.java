package com.pm.gateway;

import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

@Configuration(proxyBeanMethods = false)
class GatewayConfiguration {
    @Bean
    RouteLocator routes(RouteLocatorBuilder builder, @Value("${app.patient.url}") String patient,
                        @Value("${app.auth.url}") String auth, @Value("${app.analytics.url}") String analytics) {
        return builder.routes()
                .route("patients", route -> route.path("/patients", "/patients/**").uri(patient))
                .route("auth", route -> route.path("/auth/login", "/auth/me", "/auth/validate").uri(auth))
                .route("analytics", route -> route.path("/analytics/summary", "/analytics/activity").uri(analytics))
                .route("swagger-assets", route -> route.path("/swagger-ui.html", "/swagger-ui/**").uri(patient))
                .route("swagger-config", route -> route.path("/openapi/swagger-config")
                        .filters(f -> f.setPath("/v3/api-docs/swagger-config")).uri(patient))
                .route("patient-openapi", route -> route.path("/openapi/patients")
                        .filters(f -> f.setPath("/v3/api-docs")).uri(patient))
                .route("auth-openapi", route -> route.path("/openapi/auth")
                        .filters(f -> f.setPath("/v3/api-docs")).uri(auth))
                .route("analytics-openapi", route -> route.path("/openapi/analytics")
                        .filters(f -> f.setPath("/v3/api-docs")).uri(analytics))
                .build();
    }

    @Bean
    ReactiveJwtDecoder decoder(@Value("${app.jwt.public-key}") Resource key,
                               @Value("${app.jwt.issuer}") String issuer,
                               @Value("${app.jwt.audience}") String audience) throws IOException {
        try (var input = key.getInputStream()) {
            var decoder = NimbusReactiveJwtDecoder.withPublicKey(RsaKeyConverters.x509().convert(input)).build();
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),
                    new JwtIssuerValidator(issuer), new JwtAudienceValidator(audience),
                    new JwtClaimValidator<>("exp", Objects::nonNull)));
            return decoder;
        }
    }

    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.POST, "/auth/login").permitAll()
                        .pathMatchers(HttpMethod.GET, "/actuator/health", "/openapi/patients", "/openapi/auth",
                                "/openapi/analytics", "/openapi/swagger-config", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .pathMatchers("/patients", "/patients/**", "/auth/me", "/auth/validate",
                                "/analytics/summary", "/analytics/activity").authenticated()
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .build();
    }
}
