CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE app_user (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    email TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    roles TEXT[] NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE document (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    uploaded_by UUID NOT NULL REFERENCES app_user(id),
    title TEXT NOT NULL,
    allowed_roles TEXT[] NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE document_chunks (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    organization_id UUID NOT NULL,
    document_id UUID NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL,
    content TEXT NOT NULL,
    embedding VECTOR(1536) NOT NULL,
    allowed_roles TEXT[] NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (document_id, chunk_index)
);

CREATE TABLE query_audit (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    user_id UUID NOT NULL REFERENCES app_user(id),
    query_text TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PROCESSING', 'SUCCEEDED', 'FAILED')),
    source_document_ids UUID[] NOT NULL DEFAULT '{}',
    error_code TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ
);

CREATE INDEX document_chunks_embedding_idx
    ON document_chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX document_chunks_document_idx ON document_chunks (document_id);
CREATE INDEX query_audit_user_time_idx ON query_audit (organization_id, user_id, created_at DESC);

ALTER TABLE document ENABLE ROW LEVEL SECURITY;
ALTER TABLE document FORCE ROW LEVEL SECURITY;
ALTER TABLE document_chunks ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_chunks FORCE ROW LEVEL SECURITY;
ALTER TABLE query_audit ENABLE ROW LEVEL SECURITY;
ALTER TABLE query_audit FORCE ROW LEVEL SECURITY;

CREATE POLICY document_read_policy ON document
    FOR SELECT
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
    );
CREATE POLICY document_insert_policy ON document
    FOR INSERT
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND uploaded_by = current_setting('embedlock.user_id', true)::uuid
        AND allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
    );

CREATE POLICY chunks_read_policy ON document_chunks
    FOR SELECT
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
    );
CREATE POLICY chunks_insert_policy ON document_chunks
    FOR INSERT
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
        AND EXISTS (
            SELECT 1 FROM document d
            WHERE d.id = document_id
              AND d.organization_id = current_setting('embedlock.org_id', true)::uuid
              AND d.uploaded_by = current_setting('embedlock.user_id', true)::uuid
        )
    );

CREATE POLICY audit_select_policy ON query_audit
    FOR SELECT
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND (
            user_id = current_setting('embedlock.user_id', true)::uuid
            OR 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
        )
    );
CREATE POLICY audit_insert_policy ON query_audit
    FOR INSERT
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND user_id = current_setting('embedlock.user_id', true)::uuid
    );
CREATE POLICY audit_update_policy ON query_audit
    FOR UPDATE
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND user_id = current_setting('embedlock.user_id', true)::uuid
    )
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND user_id = current_setting('embedlock.user_id', true)::uuid
    );

GRANT SELECT, INSERT ON app_user TO embedlock_app;
GRANT SELECT, INSERT ON document TO embedlock_app;
GRANT SELECT, INSERT ON document_chunks TO embedlock_app;
GRANT SELECT, INSERT, UPDATE ON query_audit TO embedlock_app;
GRANT USAGE, SELECT ON SEQUENCE document_chunks_id_seq TO embedlock_app;
