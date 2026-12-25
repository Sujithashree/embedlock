package com.embedlock.audit;

import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.TenantContext;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private final JdbcTemplate jdbcTemplate;
    private final TenantContext tenantContext;

    public AuditService(JdbcTemplate jdbcTemplate, TenantContext tenantContext) {
        this.jdbcTemplate = jdbcTemplate;
        this.tenantContext = tenantContext;
    }

    @Transactional
    public UUID begin(AuthenticatedUser user, String query) {
        tenantContext.activate(user);
        return jdbcTemplate.queryForObject(
                """
                INSERT INTO query_audit (organization_id, user_id, query_text, status)
                VALUES (?, ?, ?, 'PROCESSING')
                RETURNING id
                """,
                UUID.class,
                user.organizationId(),
                user.id(),
                query);
    }

    @Transactional
    public void complete(AuthenticatedUser user, UUID auditId, List<UUID> sourceDocumentIds) {
        tenantContext.activate(user);
        jdbcTemplate.update(
                """
                UPDATE query_audit
                SET status = 'SUCCEEDED', source_document_ids = ?::uuid[], completed_at = now()
                WHERE id = ?
                """,
                uuidArrayLiteral(sourceDocumentIds),
                auditId);
    }

    @Transactional
    public void fail(AuthenticatedUser user, UUID auditId, String errorCode) {
        tenantContext.activate(user);
        jdbcTemplate.update(
                """
                UPDATE query_audit
                SET status = 'FAILED', error_code = ?, completed_at = now()
                WHERE id = ?
                """,
                errorCode,
                auditId);
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> recent(AuthenticatedUser user) {
        tenantContext.activate(user);
        return jdbcTemplate.query(
                """
                SELECT id, query_text, status, source_document_ids, created_at, completed_at, error_code
                FROM query_audit
                ORDER BY created_at DESC
                LIMIT 50
                """,
                (result, row) -> new AuditEntry(
                        result.getObject("id", UUID.class),
                        result.getString("query_text"),
                        result.getString("status"),
                        Arrays.asList((UUID[]) result.getArray("source_document_ids").getArray()),
                        result.getTimestamp("created_at").toInstant().toString(),
                        result.getTimestamp("completed_at") == null
                                ? null
                                : result.getTimestamp("completed_at").toInstant().toString(),
                        result.getString("error_code")));
    }

    private String uuidArrayLiteral(List<UUID> ids) {
        return "{" + ids.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(",")) + "}";
    }

    public record AuditEntry(
            UUID id,
            String query,
            String status,
            List<UUID> sourceDocumentIds,
            String createdAt,
            String completedAt,
            String errorCode) {}
}
