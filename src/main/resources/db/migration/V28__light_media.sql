-- 图片和视频传上来以后压小。原来的那一份叫 {file_key}，压好的叫 {file_key}.{version}，封面叫 {file_key}.poster
ALTER TABLE `upload_file`
  ADD COLUMN `version` VARCHAR(12) NULL COMMENT '现在给人看的是哪一份，空的就是原来传的那一份',
  ADD COLUMN `first_size` BIGINT NULL COMMENT '压之前多大，没换过就是空的',
  ADD COLUMN `first_mime` VARCHAR(100) NULL COMMENT '压之前是什么类型',
  ADD COLUMN `light` VARCHAR(10) NOT NULL DEFAULT 'NONE' COMMENT 'NONE 没压过 WAITING 等着压 OLDER 以前的文件，排在后面 SWITCHED 换好了，原来的还留几个小时 LIGHT 原来的也删了 KEPT 原来的就很小 FAILED 没压成',
  ADD COLUMN `light_note` VARCHAR(20) NULL COMMENT '没压成是为什么',
  ADD COLUMN `light_time` DATETIME NULL COMMENT '什么时候变成现在这样的',
  ADD COLUMN `poster` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '有没有封面',
  ADD COLUMN `playable` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '0 是很多浏览器放不了，等压好',
  ADD COLUMN `seconds` INT NULL COMMENT '视频有多长',
  ADD KEY `idx_light` (`light`, `id`);
