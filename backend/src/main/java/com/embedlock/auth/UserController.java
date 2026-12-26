package com.embedlock.auth;

import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.WorkspaceRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public UserController(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping
    public List<UserView> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return jdbcTemplate.query(
                "SELECT id, email, roles, created_at FROM app_user WHERE organization_id = ? ORDER BY email",
                (result, row) -> new UserView(
                        result.getObject("id", UUID.class),
                        result.getString("email"),
                        Arrays.stream((String[]) result.getArray("roles").getArray())
                                .map(WorkspaceRole::valueOf)
                                .collect(Collectors.toUnmodifiableSet()),
                        result.getTimestamp("created_at").toInstant().toString()),
                user.organizationId());
    }

    @PostMapping
    public ResponseEntity<UserView> create(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateUserRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String roles = "{" + request.roles().stream().map(Enum::name).sorted().collect(Collectors.joining(",")) + "}";
        var created = jdbcTemplate.query(
                """
                INSERT INTO app_user (organization_id, email, password_hash, roles)
                VALUES (?, ?, ?, ?::text[])
                ON CONFLICT (email) DO NOTHING
                RETURNING id, email, roles, created_at
                """,
                (result, row) -> new UserView(
                        result.getObject("id", UUID.class),
                        result.getString("email"),
                        Arrays.stream((String[]) result.getArray("roles").getArray())
                                .map(WorkspaceRole::valueOf)
                                .collect(Collectors.toUnmodifiableSet()),
                        result.getTimestamp("created_at").toInstant().toString()),
                user.organizationId(),
                email,
                passwordEncoder.encode(request.password()),
                roles);
        if (created.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists.");
        }
        UserView account = created.get(0);
        return ResponseEntity.status(HttpStatus.CREATED).body(account);
    }

    public record CreateUserRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 200) String password,
            @NotEmpty Set<@NotNull WorkspaceRole> roles) {}

    public record UserView(UUID id, String email, Set<WorkspaceRole> roles, String createdAt) {}
}
