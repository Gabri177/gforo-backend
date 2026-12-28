package com.yugao.domain.connect;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/** 来连接的程序。名字是它自己报的，不能当真。 */
@Data
@TableName("connect_client")
public class ConnectClient {
    @TableId(type = IdType.INPUT)
    private String id;
    private String name;
    /** JSON 数组 */
    private String redirectUris;
    private Date createTime;
    private Date usedTime;
    private Date freshUntil;
}
