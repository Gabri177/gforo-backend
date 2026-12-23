-- 每个称号可以换图案（icon_url 本来就有），再配一种动效。空的就由前端按图案配
ALTER TABLE `title` ADD COLUMN `effect` VARCHAR(20) NULL AFTER `icon_url`;

-- 自带的等级配上自带的图案，楼一级比一级高。已经有图的不动
UPDATE `title` t
JOIN (SELECT `id`, ROW_NUMBER() OVER (ORDER BY `condition_value`) AS n FROM `title` WHERE `buildin` = 1 AND `condition_type` = 'exp') level ON level.`id` = t.`id`
SET t.`icon_url` = CONCAT('/badges/', ELT(level.n, 'sprout', 'bricks', 'cottage', 'townhouse', 'crane', 'tower', 'pagoda'), '.svg')
WHERE level.n <= 7 AND (t.`icon_url` IS NULL OR t.`icon_url` = '');
