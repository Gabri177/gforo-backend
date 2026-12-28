package com.yugao.domain.title;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.domain.file.UploadSize;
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

    /** 有了它能传多大，见 UploadSize。只由 UploadSettings 改，改名字、换图案时不会碰到 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer imageMb;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer fileMb;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer spaceMb;

    private Integer buildin; // 是否内置称号，0：否，1：是

    public UploadSize uploadSize() {
        return new UploadSize(imageMb, fileMb, spaceMb);
    }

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
