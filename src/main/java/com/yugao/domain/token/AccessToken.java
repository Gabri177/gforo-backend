package com.yugao.domain.token;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.ToString;

import java.util.Date;

/** 给命令行工具和 agent 用的令牌。原文不在这里，也不在别处，只有哈希。 */
@Data
@TableName("access_token")
public class AccessToken {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String name;
    @ToString.Exclude
    private String tokenHash;
    private String hint;
    private String scopes;
    private Date createTime;
    private Date expireTime;
    private Date lastUsedTime;
    private String lastUsedIp;
    /** 是哪条连接的，见 app_connection。空的是自己动手建的 */
    private Long connectionId;
    /** 刷新以后给出去的，还没人用过 */
    private Boolean unused;
    /** 同一台电脑上另外开着的窗口用的那一个，见 Connections */
    @ToString.Exclude
    private String windowHash;
    private Date windowTime;
    private Date windowUntil;

    public boolean expired() {
        return expireTime != null && !expireTime.after(new Date());
    }

    /** 哪个窗口都不能用了。 */
    public boolean over() {
        return expired() && (windowUntil == null || !windowUntil.after(new Date()));
    }
}
