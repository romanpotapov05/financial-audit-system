-- Foreign keys cascade to audit data, user memberships and Envers history.
-- Keep the role catalog and Liquibase metadata intact.
TRUNCATE departments, users, audits, revinfo, audit_reference_counters RESTART IDENTITY CASCADE;

INSERT INTO departments (code, name, cost_center) VALUES
    ('FIN', 'Finance', 'CC-100'),
    ('IT', 'Information Technology', 'CC-200'),
    ('OPS', 'Operations', 'CC-300');
