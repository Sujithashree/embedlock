CREATE TABLE document_permission_audit (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    actor_id UUID NOT NULL REFERENCES app_user(id),
    actor_email TEXT NOT NULL,
    document_id UUID NOT NULL REFERENCES document(id),
    previous_roles TEXT[] NOT NULL,
    allowed_roles TEXT[] NOT NULL,
    updated_chunks INTEGER NOT NULL CHECK (updated_chunks >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX document_permission_audit_org_time_idx
    ON document_permission_audit (organization_id, created_at DESC);

ALTER TABLE document_permission_audit ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_permission_audit FORCE ROW LEVEL SECURITY;

CREATE POLICY document_permission_audit_select_policy ON document_permission_audit
    FOR SELECT
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
    );
CREATE POLICY document_permission_audit_insert_policy ON document_permission_audit
    FOR INSERT
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND actor_id = current_setting('embedlock.user_id', true)::uuid
        AND 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
    );

DROP POLICY document_read_policy ON document;
CREATE POLICY document_read_policy ON document
    FOR SELECT
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND (
            allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
            OR 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
        )
    );

DROP POLICY chunks_read_policy ON document_chunks;
CREATE POLICY chunks_read_policy ON document_chunks
    FOR SELECT
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND (
            allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
            OR 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
        )
    );

CREATE POLICY document_admin_update_policy ON document
    FOR UPDATE
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
    )
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
    );

CREATE POLICY chunks_admin_update_policy ON document_chunks
    FOR UPDATE
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
    )
    WITH CHECK (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND 'ADMIN' = ANY(string_to_array(current_setting('embedlock.roles', true), ','))
    );

GRANT UPDATE ON document TO embedlock_app;
GRANT UPDATE ON document_chunks TO embedlock_app;
GRANT SELECT, INSERT ON document_permission_audit TO embedlock_app;
