package com.yugao.mapper.event;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface EventDoneMapper {

    /** 记过了就返回 0 */
    @Insert("INSERT IGNORE INTO event_done (event_id) VALUES (#{id})")
    int begin(@Param("id") String id);

    @Delete("DELETE FROM event_done WHERE done_time < NOW() - INTERVAL 7 DAY LIMIT 5000")
    int forget();
}
