package com.yugao.mapper.notification;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.notification.NotificationRead;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;

@Mapper
public interface NotificationReadMapper extends BaseMapper<NotificationRead> {

    /** 没读过的都标为已读，发给所有人的也算。哪些算没读过，和 NotificationMapper.getUnreadNotifications 一样 */
    @Insert("INSERT IGNORE INTO notification_read (notification_id, user_id, read_time) SELECT n.id, #{me}, #{now} FROM notification n " +
            "LEFT JOIN notification_read r ON r.notification_id = n.id AND r.user_id = #{me} " +
            "WHERE r.notification_id IS NULL AND n.status = 1 AND (n.target_id IN (#{me}, 0) OR n.type = 5) AND n.type <> #{but}")
    int readAll(@Param("me") Long me, @Param("now") Date now, @Param("but") int but);
}
