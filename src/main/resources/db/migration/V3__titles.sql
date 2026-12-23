-- 按称号查“谁有”，还有数人数
CREATE INDEX `idx_title` ON `user_title` (`title_id`, `gain_time`);

-- 自带的等级称号换成中文名。已经改过名字的不动
UPDATE `title` SET `name` = '新邻居', `description` = '刚搬进来，请多关照' WHERE `buildin` = 1 AND `name` = 'Greenhorn';
UPDATE `title` SET `name` = '小工', `description` = '开始添砖加瓦了' WHERE `buildin` = 1 AND `name` = 'Explorer';
UPDATE `title` SET `name` = '砌砖手', `description` = '一层一层，盖得很稳' WHERE `buildin` = 1 AND `name` = 'Trailblazer';
UPDATE `title` SET `name` = '老师傅', `description` = '楼里有口皆碑' WHERE `buildin` = 1 AND `name` = 'Veteran';
UPDATE `title` SET `name` = '工头', `description` = '带着大家一起盖' WHERE `buildin` = 1 AND `name` = 'Expert';
UPDATE `title` SET `name` = '总工', `description` = '哪栋楼都少不了这一位' WHERE `buildin` = 1 AND `name` = 'Master';
UPDATE `title` SET `name` = '鲁班', `description` = '祖师爷来了' WHERE `buildin` = 1 AND `name` = 'Legend';

-- 以前一次涨过好几级时，中间的等级会漏掉，这里补上
INSERT INTO `user_title` (`user_id`, `title_id`, `gain_time`)
SELECT u.`id`, t.`id`, NOW()
FROM `user` u
JOIN `title` t ON t.`condition_type` = 'exp' AND t.`condition_value` <= u.`exp_points`
LEFT JOIN `user_title` had ON had.`user_id` = u.`id` AND had.`title_id` = t.`id`
WHERE u.`status` <> 0 AND had.`user_id` IS NULL;

-- 以前升级后要自己去换，很多人一直戴着注册时的那个。还戴着最低一级的，换成现在的等级
UPDATE `user` u
JOIN (SELECT `id` FROM `title` WHERE `condition_type` = 'exp' ORDER BY `condition_value` LIMIT 1) lowest
SET u.`title_id` = (SELECT t.`id` FROM `title` t
                    WHERE t.`condition_type` = 'exp' AND t.`condition_value` <= GREATEST(u.`exp_points`, 0)
                    ORDER BY t.`condition_value` DESC LIMIT 1),
    u.`update_time` = u.`update_time`
WHERE u.`title_id` IS NULL OR u.`title_id` = lowest.`id`;
