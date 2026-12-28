package com.yugao.mapper.moderation;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.moderation.AdminLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AdminLogMapper extends BaseMapper<AdminLog> {

    /** 做过管理操作的所有人 */
    @Select("SELECT DISTINCT actor_id FROM admin_log")
    List<Long> actors();
}
