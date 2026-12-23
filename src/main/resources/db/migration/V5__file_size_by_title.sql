-- 有了这个称号，单个文件最大能传多少 MB。一个人按自己有的称号里最大的算，空的或 0 就是不加
ALTER TABLE `title` ADD COLUMN `file_mb` INT NULL AFTER `effect`;

-- 自带的七个等级，一级比一级能传的大
UPDATE `title` t
JOIN (SELECT `id`, ROW_NUMBER() OVER (ORDER BY `condition_value`) AS n FROM `title` WHERE `buildin` = 1 AND `condition_type` = 'exp') level ON level.`id` = t.`id`
SET t.`file_mb` = ELT(level.n, 50, 100, 200, 300, 500, 700, 1024)
WHERE level.n <= 7;
