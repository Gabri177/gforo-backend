package com.yugao.domain.moderation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("user_mute")
public class UserMute {

    @TableId(type = IdType.INPUT)
    private Long userId;
    private Date untilTime;
    private String reason;
    private Long operatorId;
    private Date createTime;
}
