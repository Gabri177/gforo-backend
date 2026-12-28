-- 每一级能传多大，分三样：一张图片、一个视频或文件、一共能存多少。一个人按自己有的称号里最大的算，空的就是不加
ALTER TABLE `title`
  MODIFY COLUMN `file_mb` INT NULL COMMENT '一个视频或文件最大多少 MB',
  ADD COLUMN `image_mb` INT NULL COMMENT '一张图片最大多少 MB' AFTER `effect`,
  ADD COLUMN `space_mb` INT NULL COMMENT '一共能存多少 MB' AFTER `file_mb`;

-- 每个人现在能传多大，改完还是多大。总空间以前是单个文件的几倍，现在写成数字。
-- 以前写在 application.yml 里的几个数，由 spring.flyway.placeholders 带进来，自己改过的也照改过的算
UPDATE `title` SET `file_mb` = IF(`file_mb` > 0, LEAST(`file_mb`, ${upload-file-ceiling-mb}), NULL) WHERE `file_mb` IS NOT NULL;
UPDATE `title` SET `space_mb` = `file_mb` * ${upload-quota-times} WHERE `file_mb` IS NOT NULL;

-- 还没有等级的人从这几个数开始
INSERT INTO `system_setting` (`setting_key`, `setting_value`)
VALUES ('upload.image-mb', ${upload-image-mb}),
       ('upload.file-mb', LEAST(${upload-start-file-mb}, ${upload-file-ceiling-mb})),
       ('upload.space-mb', LEAST(${upload-start-file-mb}, ${upload-file-ceiling-mb}) * ${upload-quota-times});

-- 一次可以改很多级，改之前和之后都要记下来，两千字不够
ALTER TABLE `admin_log` MODIFY COLUMN `detail` TEXT NULL COMMENT 'JSON，由前端按界面语言显示';

-- 只有站长可以改
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('system:upload:any', '管理图片和视频', '每一级能传多大，要不要压缩', 'PUT', '/admin/settings/uploads', 1, 0);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'system:upload:any'
WHERE r.`name` = 'ROLE_SUPER_ADMIN';
