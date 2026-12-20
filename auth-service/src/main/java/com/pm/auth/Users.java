package com.pm.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class Users {
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final String dummyHash = bcrypt.encode(java.util.UUID.randomUUID().toString());

    Users(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Bean
    ApplicationRunner bootstrapAccount(@Value("${app.auth.bootstrap-email}") String email,
                                       @Value("${app.auth.bootstrap-password}") String password) {
        return args -> {
            if (email.isBlank() && password.isEmpty()) {
                return;
            }
            if (!email.matches("[^\s@]+@[^\s@]+") || email.length() > 254
                    || password.length() < 12 || passwordBytes(password) > 72) {
                throw new IllegalArgumentException("Set a valid bootstrap email and a password of 12–72 bytes");
            }
            String normalized = normalize(email);
            if (findHash(normalized).isEmpty()) {
                jdbc.update("INSERT INTO auth_user (email, password_hash) VALUES (?, ?) ON CONFLICT DO NOTHING",
                        normalized, bcrypt.encode(password));
            }
        };
    }

    Optional<String> authenticate(String email, String password) {
        String normalized = normalize(email);
        Optional<String> hash = findHash(normalized);
        if (passwordBytes(password) > 72 || !bcrypt.matches(password, hash.orElse(dummyHash))) {
            return Optional.empty();
        }
        return hash.map(ignored -> normalized);
    }

    private Optional<String> findHash(String email) {
        return jdbc.queryForList("SELECT password_hash FROM auth_user WHERE email = ?", String.class, email)
                .stream().findFirst();
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static int passwordBytes(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length;
    }
}
