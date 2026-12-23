package com.yugao.mapper.system;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.system.SystemSetting;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SystemSettingMapper extends BaseMapper<SystemSetting> {

    @Insert("INSERT INTO system_setting (setting_key, setting_value, updated_by) " +
            "VALUES (#{key}, #{value}, #{userId}) " +
            "ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value), updated_by = VALUES(updated_by)")
    int upsert(@Param("key") String key, @Param("value") String value, @Param("userId") Long userId);
}
