package com.pm.auth;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@OpenAPIDefinition(servers = @Server(url = "/"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@RestController
@RequestMapping("/auth")
class AuthController {
    private final Users users;
    private final JwtEncoder encoder;
    private final String issuer;
    private final String audience;
    private final Duration ttl;

    AuthController(Users users, JwtEncoder encoder, @Value("${app.jwt.issuer}") String issuer,
                   @Value("${app.jwt.audience}") String audience, @Value("${app.jwt.ttl}") Duration ttl) {
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("JWT_TTL must be positive");
        }
        this.users = users;
        this.encoder = encoder;
        this.issuer = issuer;
        this.audience = audience;
        this.ttl = ttl;
    }

    @PostMapping("/login")
    Token login(@Valid @RequestBody Login request) {
        String email = users.authenticate(request.email(), request.password())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(email)
                .issuedAt(now).expiresAt(now.plus(ttl)).build();
        return new Token(encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue(), "Bearer", ttl.toSeconds());
    }

    @SecurityRequirement(name = "bearerAuth")
    @GetMapping({"/me", "/validate"})
    Identity identity(@AuthenticationPrincipal Jwt token) {
        return new Identity(token.getSubject());
    }

    record Login(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
    record Token(String token, String tokenType, long expiresIn) {}
    record Identity(String email) {}
}
