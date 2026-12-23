package com.yugao.vo.title;

import com.yugao.enums.TitleConditionTypeEnum;
import lombok.Data;

@Data
public class ManagedTitleVO {

    private Long id;
    private String name;
    private String description;
    private TitleConditionTypeEnum conditionType;
    private Integer conditionValue;
    private String iconUrl;
    private String effect;
    private Integer fileMb;
    private Integer buildin;
    /** 多少人有，不算已注销的 */
    private Long holders;
}
