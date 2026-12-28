package com.yugao.domain.connect;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.ConnectionEndEnum;
import lombok.Data;

import java.util.Date;

/** 一条连接：一台电脑上的命令行，或者一个 agent。它的令牌是 access_token 里 connection_id 指回来的那一个。 */
@Data
@TableName("app_connection")
public class AppConnection {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String clientId;
    private String deviceHash;
    /** 常常带着真名，只给本人看 */
    private String name;
    private String place;
    private Integer epoch;
    private Integer turn;
    private Integer turnBase;
    private String turnVoid;
    private Date turnTime;
    private String turnIp;
    private String turnAgent;
    private Date createTime;
    private Date approveTime;
    private String approveIp;
    private Date warnedFor;
    private Date endTime;
    private ConnectionEndEnum endReason;

    /** 从它的令牌那里查来的 */
    @TableField(exist = false)
    private Date usedTime;

    public boolean live() {
        return endTime == null;
    }
}
