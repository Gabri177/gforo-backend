package com.yugao.domain.title;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.TitleConditionTypeEnum;
import lombok.Data;

@Data
@TableName("title")
public class Title {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    private String description;

    private TitleConditionTypeEnum conditionType; // 如："exp", "post_count", "sign_in_days"

    private Integer conditionValue;

    /** 图案：自带的是 /badges/ 下的一张，也可以是上传的图 */
    private String iconUrl;

    /** 动效的名字，空的就由前端按图案配 */
    private String effect;

    /** 有了它，单个文件最大能传多少 MB。空的或 0 就是不加 */
    private Integer fileMb;

    private Integer buildin; // 是否内置称号，0：否，1：是

    public static Title getDefaultTitle(){
        Title title = new Title();
        title.setId(0L);
        title.setName("unSet");
        title.setDescription("Set your title in profile");
        title.setConditionType(TitleConditionTypeEnum.EXP);
        title.setConditionValue(0);
        title.setIconUrl("");
        title.setBuildin(0);
        return title;
    }
}
