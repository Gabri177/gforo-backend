package com.yugao.vo.system;

import com.yugao.enums.MailEncryptionEnum;
import lombok.Data;

import java.util.Date;

@Data
public class MailSettingVO {
    private String host;
    private Integer port;
    private MailEncryptionEnum encryption;
    private String username;
    private String fromName;
    private Boolean passwordSet; // 只告诉前端有没有设置，不返回密码
    private String source;       // database: 管理页面保存的 / file: 配置文件里的 / none: 还没设置
    private Date updateTime;
}
