package com.embedlock.config;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DemoData implements CommandLineRunner {
    private static final UUID DEMO_ORGANIZATION = UUID.fromString("947838a0-a38a-45d7-aa2f-a95d85063072");

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;
    private final String password;

    public DemoData(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            @Value("${embedlock.demo.seed}") boolean enabled,
            @Value("${embedlock.demo.password}") String password) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
        this.password = password;
    }

    @Override
    public void run(String... args) {
        if (!enabled) {
            return;
        }
        if (password.length() < 12) {
            throw new IllegalStateException("The demo password must be at least 12 characters.");
        }
        addUser("admin@embedlock.local", "{ADMIN,EDITOR,READER}");
        addUser("reader@embedlock.local", "{READER}");
    }

    private void addUser(String email, String roles) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app_user WHERE email = ?", Integer.class, email);
        if (count != null && count == 0) {
            jdbcTemplate.update(
                    "INSERT INTO app_user (organization_id, email, password_hash, roles) VALUES (?, ?, ?, ?::text[])",
                    DEMO_ORGANIZATION,
                    email,
                    passwordEncoder.encode(password),
                    roles);
        }
    }
}
