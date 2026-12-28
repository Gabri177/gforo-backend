package com.yugao.vo.title;

import com.yugao.enums.TitleConditionTypeEnum;
import lombok.Data;

@Data
public class TitleVO {

    private Long id;

    private String name;

    private String description;

    private TitleConditionTypeEnum conditionType; // 如："exp", "post_count", "sign_in_days"

    private Integer conditionValue;

    private String iconUrl;

    private String effect;

    /** 有了它能传多大，见 UploadSize。空的就是不加 */
    private Integer imageMb;
    private Integer fileMb;
    private Integer spaceMb;

    private Integer buildin;
}
