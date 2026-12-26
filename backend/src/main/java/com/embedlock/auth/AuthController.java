package com.embedlock.auth;

import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.JwtService;
import com.embedlock.security.WorkspaceRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
        Set<WorkspaceRole> roles = Arrays.stream(account.roles())
                .map(WorkspaceRole::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        var user = new AuthenticatedUser(account.id(), account.organizationId(), account.email(), roles);
        return new LoginResponse(jwtService.issue(user), user.email(), user.roles());
    }

    @PutMapping("/password")
    public void updatePassword(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody PasswordUpdateRequest request) {
        var passwordHashes = jdbcTemplate.query(
                "SELECT password_hash FROM app_user WHERE id = ? AND organization_id = ?",
                (result, row) -> result.getString("password_hash"),
                user.id(),
                user.organizationId());
        if (passwordHashes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "The account no longer exists.");
        }
        String passwordHash = passwordHashes.get(0);
        if (!passwordEncoder.matches(request.currentPassword(), passwordHash)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The current password is incorrect.");
        }
        jdbcTemplate.update(
                "UPDATE app_user SET password_hash = ? WHERE id = ? AND organization_id = ?",
                passwordEncoder.encode(request.newPassword()),
                user.id(),
                user.organizationId());
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(max = 200) String password) {}

    public record LoginResponse(String token, String email, Set<WorkspaceRole> roles) {}

    public record PasswordUpdateRequest(
            @NotBlank @Size(max = 200) String currentPassword,
            @NotBlank @Size(min = 12, max = 200) String newPassword) {}

    private record Account(UUID id, UUID organizationId, String email, String passwordHash, String[] roles) {}
}
