package com.yugao.domain.system;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("system_setting")
public class SystemSetting {

    @TableId(type = IdType.INPUT)
    private String settingKey;
    private String settingValue;
    private Long updatedBy;
    private Date updateTime;
}
