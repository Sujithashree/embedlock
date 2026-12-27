CREATE POLICY document_delete_policy ON document
    FOR DELETE
    USING (
        organization_id = current_setting('embedlock.org_id', true)::uuid
        AND allowed_roles && string_to_array(current_setting('embedlock.roles', true), ',')
    );

GRANT DELETE ON document TO embedlock_app;
