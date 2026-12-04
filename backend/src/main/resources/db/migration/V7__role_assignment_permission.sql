-- Role assignment is more sensitive than viewing users; make it an explicit capability.
INSERT INTO sys_permission (code, name, description)
SELECT 'system:role:edit', '分配角色', '创建或修改用户时分配系统角色'
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'system:role:edit');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'ADMIN' AND p.code = 'system:role:edit'
  AND NOT EXISTS (
    SELECT 1 FROM sys_role_permission rp
    WHERE rp.role_id = r.id AND rp.permission_id = p.id
  );
