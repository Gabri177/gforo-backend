package com.yugao.domain.moderation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.AdminActionEnum;
import lombok.Data;

import java.util.Date;

@Data
@TableName("admin_log")
public class AdminLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long actorId;
    private AdminActionEnum action;
    private AdminActionEnum.Kind kind;
    private String targetType;
    private Long targetId;
    private String targetName;
    private String detail;
    private Date createTime;
}
