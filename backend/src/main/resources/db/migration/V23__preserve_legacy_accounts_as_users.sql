-- Preserve every account and historical role assignment. The application accepts
-- only ADMIN and USER; former staff become passengers with no card linked yet.
INSERT INTO user_roles(user_id,role_name)
SELECT DISTINCT legacy.user_id,'USER'
FROM user_roles legacy
WHERE legacy.role_name IN ('OPERATOR','AUDITOR')
  AND NOT EXISTS (SELECT 1 FROM user_roles admin_role WHERE admin_role.user_id=legacy.user_id AND admin_role.role_name='ADMIN')
  AND NOT EXISTS (SELECT 1 FROM user_roles user_role WHERE user_role.user_id=legacy.user_id AND user_role.role_name='USER');
