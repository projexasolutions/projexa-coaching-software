-- Add Homework management to the permission catalog and grant it to institute owners/admins.
INSERT INTO permissions(code,description)
VALUES ('homework.manage','Create, update, delete and grade homework')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions(role_id,permission_id)
SELECT r.id,p.id
FROM roles r
JOIN permissions p ON p.code='homework.manage'
WHERE r.code IN ('INSTITUTE_OWNER','INSTITUTE_ADMIN')
ON CONFLICT DO NOTHING;
