package com.embedlock.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class TenantContext {
    private final JdbcTemplate jdbcTemplate;

    public TenantContext(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void activate(AuthenticatedUser user) {
        jdbcTemplate.queryForObject(
                "SELECT set_config('embedlock.user_id', ?, true) || "
                        + "set_config('embedlock.org_id', ?, true) || "
                        + "set_config('embedlock.roles', ?, true)",
                String.class,
                user.id().toString(),
                user.organizationId().toString(),
                user.roleSetting());
    }
}
