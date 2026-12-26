package com.embedlock.service;

import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.TenantContext;
import com.embedlock.security.WorkspaceRole;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentPermissionService {
    private final JdbcTemplate jdbcTemplate;
    private final TenantContext tenantContext;

    public DocumentPermissionService(JdbcTemplate jdbcTemplate, TenantContext tenantContext) {
        this.jdbcTemplate = jdbcTemplate;
        this.tenantContext = tenantContext;
    }

    @Transactional
    public PermissionUpdate updateDocumentPermissions(
            AuthenticatedUser actor,
            UUID documentId,
            List<WorkspaceRole> requestedRoles) {
        tenantContext.activate(actor);
        List<WorkspaceRole> newRoles = requestedRoles.stream().distinct().sorted().toList();
        String newRoleArray = roleArray(newRoles);
        List<WorkspaceRole> previousRoles = jdbcTemplate.query(
                "SELECT allowed_roles FROM document WHERE id = ? AND organization_id = ?",
                (result, row) -> Arrays.stream((String[]) result.getArray("allowed_roles").getArray())
                        .map(WorkspaceRole::valueOf)
                        .toList(),
                documentId,
                actor.organizationId())
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found."));

        int updatedDocuments = jdbcTemplate.update(
                "UPDATE document SET allowed_roles = ?::text[] WHERE id = ? AND organization_id = ?",
                newRoleArray,
                documentId,
                actor.organizationId());
        if (updatedDocuments != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found.");
        }

        int updatedChunks = jdbcTemplate.update(
                "UPDATE document_chunks SET allowed_roles = ?::text[] WHERE document_id = ? AND organization_id = ?",
                newRoleArray,
                documentId,
                actor.organizationId());

        jdbcTemplate.update(
                """
                INSERT INTO document_permission_audit
                    (organization_id, actor_id, actor_email, document_id, previous_roles, allowed_roles, updated_chunks)
                VALUES (?, ?, ?, ?, ?::text[], ?::text[], ?)
                """,
                actor.organizationId(),
                actor.id(),
                actor.email(),
                documentId,
                roleArray(previousRoles),
                newRoleArray,
                updatedChunks);

        return new PermissionUpdate(documentId, newRoles, updatedChunks);
    }

    @Transactional(readOnly = true)
    public List<PermissionChange> recentChanges(AuthenticatedUser actor) {
        tenantContext.activate(actor);
        return jdbcTemplate.query(
                """
                SELECT id, document_id, actor_email, previous_roles, allowed_roles, updated_chunks, created_at
                FROM document_permission_audit
                WHERE organization_id = ?
                ORDER BY created_at DESC
                LIMIT 100
                """,
                (result, row) -> new PermissionChange(
                        result.getObject("id", UUID.class),
                        result.getObject("document_id", UUID.class),
                        result.getString("actor_email"),
                        Arrays.stream((String[]) result.getArray("previous_roles").getArray())
                                .map(WorkspaceRole::valueOf)
                                .toList(),
                        Arrays.stream((String[]) result.getArray("allowed_roles").getArray())
                                .map(WorkspaceRole::valueOf)
                                .toList(),
                        result.getInt("updated_chunks"),
                        result.getTimestamp("created_at").toInstant().toString()),
                actor.organizationId());
    }

    private String roleArray(List<WorkspaceRole> roles) {
        return "{" + roles.stream().map(Enum::name).sorted().collect(Collectors.joining(",")) + "}";
    }

    public record PermissionUpdate(UUID documentId, List<WorkspaceRole> allowedRoles, int chunksUpdated) {}

    public record PermissionChange(
            UUID id,
            UUID documentId,
            String actorEmail,
            List<WorkspaceRole> previousRoles,
            List<WorkspaceRole> allowedRoles,
            int chunksUpdated,
            String createdAt) {}
}
