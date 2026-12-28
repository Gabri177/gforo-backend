package com.yugao.domain.connect;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.ConnectRequestEnum;
import lombok.Data;
import lombok.ToString;

import java.util.Date;

/** 正在等人点“连上”的一次请求。 */
@Data
@TableName("connect_request")
public class ConnectRequest {
    @TableId(type = IdType.AUTO)
    private Long id;
    @ToString.Exclude
    private String askHash;
    @ToString.Exclude
    private String userCode;
    @ToString.Exclude
    private String secretHash;
    private String clientId;
    private String name;
    private String deviceHash;
    private String redirectUri;
    @ToString.Exclude
    private String state;
    private String challenge;
    private String scopes;
    private String ip;
    private ConnectRequestEnum status;
    private Long userId;
    private Long connectionId;
    private Date pollTime;
    private Integer pollSeconds;
    private Date createTime;
    private Date expireTime;

    public boolean expired(Date now) {
        return !expireTime.after(now);
    }
}
