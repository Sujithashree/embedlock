package com.embedlock.auth;

import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        var users = jdbcTemplate.query(
                "SELECT id, organization_id, email, password_hash, roles FROM app_user WHERE email = ?",
                (result, row) -> new Account(
                        result.getObject("id", UUID.class),
                        result.getObject("organization_id", UUID.class),
                        result.getString("email"),
                        result.getString("password_hash"),
                        (String[]) result.getArray("roles").getArray()),
                request.email().trim().toLowerCase(Locale.ROOT));
        if (users.isEmpty() || !passwordEncoder.matches(request.password(), users.get(0).passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        Account account = users.get(0);
        Set<com.embedlock.security.WorkspaceRole> roles = java.util.Arrays.stream(account.roles())
                .map(com.embedlock.security.WorkspaceRole::valueOf)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        var user = new AuthenticatedUser(account.id(), account.organizationId(), account.email(), roles);
        return new LoginResponse(jwtService.issue(user), user.email(), user.roles());
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(max = 200) String password) {}

    public record LoginResponse(String token, String email, Set<com.embedlock.security.WorkspaceRole> roles) {}

    private record Account(UUID id, UUID organizationId, String email, String passwordHash, String[] roles) {}
}
