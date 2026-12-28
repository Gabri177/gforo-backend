package com.yugao.domain.board;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.*;
import com.yugao.enums.StatusEnum;
import lombok.Data;

import java.util.Date;

@Data
@TableName("board")
public class Board {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    private String description;

    private StatusEnum status;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    private String iconUrl;

    /** 不显示是谁写的。有帖子以后不能再改，见 BoardBusinessServiceImpl */
    private Boolean anonymous;

    /** 到这时候自动封存，只能看。空就是一直开着 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Date closeTime;

    private Long categoryId; // 属于哪个大分类，空或 0 表示没分
}
