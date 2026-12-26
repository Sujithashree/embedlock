package com.embedlock.dto;

import com.embedlock.security.WorkspaceRole;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record UpdatePermissionsRequest(
        @NotEmpty(message = "At least one allowed role must be provided")
        List<@NotNull WorkspaceRole> allowedRoles) {}
