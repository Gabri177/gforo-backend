package com.yugao.vo.system;

import com.yugao.domain.file.Compression;
import com.yugao.domain.file.UploadSize;
import com.yugao.enums.TitleConditionTypeEnum;

import java.util.Date;
import java.util.List;

/**
 * 后台“图片和视频”那一页。
 *
 * @param start   还没有等级的人能传多大，三样都有
 * @param most    每一样最大能填多少
 * @param titles  所有称号，等级在前，从低到高。没写的是空的
 * @param version 保存时要带回来，用来看有没有别人先改过
 */
public record UploadSettingsVO(UploadSize start, UploadSize most, List<Row> titles, String version, Date updateTime,
                               Compression compression) {

    public record Row(Long id, String name, String description, String iconUrl, String effect, TitleConditionTypeEnum conditionType, Integer conditionValue,
                      Integer imageMb, Integer fileMb, Integer spaceMb) {
    }

    /** 这样改的话，people 个人能传的会变少；其中 full 个人现在存的已经超过新的总空间 */
    public record Effect(long people, long full) {
    }
}
