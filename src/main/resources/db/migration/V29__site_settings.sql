-- 网站网址、验证码多久有效、多久能改一次用户名和邮箱，都在后台“网站”里改。没改过的照 application.yml 里的算
-- 只有站长可以改
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('system:site:any', '管理网站设置', '网站网址、验证码和改名的时间', 'PUT', '/admin/settings/site', 1, 0);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'system:site:any'
WHERE r.`name` = 'ROLE_SUPER_ADMIN';
