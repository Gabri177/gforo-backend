package com.yugao.mapper.moderation;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.moderation.UserMute;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMuteMapper extends BaseMapper<UserMute> {

    /** 已经在禁言的，换成新的时间和原因 */
    @Insert("INSERT INTO user_mute (user_id, until_time, reason, operator_id, create_time) " +
            "VALUES (#{userId}, #{untilTime}, #{reason}, #{operatorId}, #{createTime}) " +
            "ON DUPLICATE KEY UPDATE until_time = VALUES(until_time), reason = VALUES(reason), " +
            "operator_id = VALUES(operator_id), create_time = VALUES(create_time)")
    int save(UserMute mute);
}
