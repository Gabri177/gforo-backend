-- 这几项管理员本来就有，或者站长可能想单独交给别人，所以要能分给新建的身份。
-- 邮箱和登录方式（level 0）仍然只有站长能碰
UPDATE `permission` SET `level` = 1
WHERE `code` IN ('user:logout:any', 'user:password:change:any', 'user:delete:any', 'carousel:add:any', 'carousel:update:any', 'carousel:delete:any');
