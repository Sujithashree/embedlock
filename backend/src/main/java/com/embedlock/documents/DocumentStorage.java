package com.embedlock.documents;

import com.embedlock.model.RetrievedChunk;
import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.TenantContext;
import com.embedlock.security.WorkspaceRole;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class DocumentStorage {
    private final JdbcTemplate jdbcTemplate;
    private final TenantContext tenantContext;

    public DocumentStorage(JdbcTemplate jdbcTemplate, TenantContext tenantContext) {
        this.jdbcTemplate = jdbcTemplate;
        this.tenantContext = tenantContext;
    }

    @Transactional
    public DocumentView insert(
            AuthenticatedUser user,
            String title,
            List<WorkspaceRole> allowedRoles,
            List<String> chunks,
            List<List<Float>> embeddings) {
        tenantContext.activate(user);
        String rolesArray = arrayLiteral(allowedRoles.stream().map(Enum::name).toList());
        UUID documentId = jdbcTemplate.queryForObject(
                """
                INSERT INTO document (organization_id, uploaded_by, title, allowed_roles)
                VALUES (?, ?, ?, ?::text[])
                RETURNING id
                """,
                UUID.class,
                user.organizationId(),
                user.id(),
                title,
                rolesArray);
        String insertChunkSql = """
                INSERT INTO document_chunks
                    (organization_id, document_id, chunk_index, content, embedding, allowed_roles)
                VALUES (?, ?, ?, ?, ?::vector, ?::text[])
                """;
        List<Integer> indices = IntStream.range(0, chunks.size()).boxed().toList();
        for (int start = 0; start < indices.size(); start += 100) {
            List<Integer> batch = indices.subList(start, Math.min(start + 100, indices.size()));
            jdbcTemplate.batchUpdate(insertChunkSql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement statement, int position) throws java.sql.SQLException {
                    int index = batch.get(position);
                    statement.setObject(1, user.organizationId());
                    statement.setObject(2, documentId);
                    statement.setInt(3, index);
                    statement.setString(4, chunks.get(index));
                    statement.setString(5, vectorLiteral(embeddings.get(index)));
                    statement.setString(6, rolesArray);
                }

                @Override
                public int getBatchSize() {
                    return batch.size();
                }
            });
        }
        return new DocumentView(documentId, title, allowedRoles, chunks.size());
    }

    @Transactional(readOnly = true)
    public List<DocumentView> list(AuthenticatedUser user) {
        tenantContext.activate(user);
        return jdbcTemplate.query(
                """
                SELECT d.id, d.title, d.allowed_roles, d.created_at,
                       (SELECT count(*) FROM document_chunks c WHERE c.document_id = d.id) AS chunk_count
                FROM document d
                ORDER BY d.created_at DESC
                """,
                (result, row) -> new DocumentView(
                        result.getObject("id", UUID.class),
                        result.getString("title"),
                        roles(result.getArray("allowed_roles").getArray()),
                        result.getInt("chunk_count"),
                        result.getTimestamp("created_at").toInstant().toString()));
    }

    @Transactional
    public void delete(AuthenticatedUser user, UUID documentId) {
        tenantContext.activate(user);
        int deleted = jdbcTemplate.update(
                "DELETE FROM document WHERE id = ? AND organization_id = ?",
                documentId,
                user.organizationId());
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found.");
        }
    }

    @Transactional(readOnly = true)
    public List<RetrievedChunk> search(AuthenticatedUser user, List<Float> embedding, int limit) {
        tenantContext.activate(user);
        return jdbcTemplate.query(
                """
                SELECT c.document_id, d.title, c.chunk_index, c.content,
                       1 - (c.embedding <=> ?::vector) AS score
                FROM document_chunks c
                JOIN document d ON d.id = c.document_id
                ORDER BY c.embedding <=> ?::vector
                LIMIT ?
                """,
                (result, row) -> new RetrievedChunk(
                        result.getObject("document_id", UUID.class),
                        result.getString("title"),
                        result.getInt("chunk_index"),
                        result.getString("content"),
                        result.getDouble("score")),
                vectorLiteral(embedding),
                vectorLiteral(embedding),
                limit);
    }

    private List<WorkspaceRole> roles(Object array) {
        String[] values = (String[]) array;
        return java.util.Arrays.stream(values).map(WorkspaceRole::valueOf).toList();
    }

    static String arrayLiteral(List<String> values) {
        return "{" + String.join(",", values) + "}";
    }

    static String vectorLiteral(List<Float> values) {
        return "[" + values.stream().map(value -> value.toString()).collect(java.util.stream.Collectors.joining(",")) + "]";
    }

    public record DocumentView(
            UUID id,
            String title,
            List<WorkspaceRole> allowedRoles,
            int chunkCount,
            String createdAt) {
        public DocumentView(UUID id, String title, List<WorkspaceRole> allowedRoles, int chunkCount) {
            this(id, title, allowedRoles, chunkCount, null);
        }
    }
}
