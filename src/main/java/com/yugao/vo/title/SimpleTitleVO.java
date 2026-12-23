package com.yugao.vo.title;

import com.yugao.enums.TitleConditionTypeEnum;
import lombok.Data;

@Data
public class SimpleTitleVO {

    private Long id;
    private String titleName;
    private String titleDesc;
    /** 等级称号是 exp，管理员发的是 system */
    private TitleConditionTypeEnum conditionType;
    private String iconUrl;
    private String effect;
}
