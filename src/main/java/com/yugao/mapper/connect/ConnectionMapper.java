package com.yugao.mapper.connect;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.connect.AppConnection;
import com.yugao.enums.ConnectionEndEnum;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;
import java.util.List;

@Mapper
public interface ConnectionMapper extends BaseMapper<AppConnection> {

    String WITH_USE = "SELECT c.*, t.last_used_time AS used_time FROM app_connection c LEFT JOIN access_token t ON t.connection_id = c.id ";
    String LAST = "GREATEST(c.approve_time, COALESCE(c.turn_time, c.approve_time), COALESCE(t.last_used_time, c.approve_time))";

    /** 要在事务里用。同一条连接的刷新、断开都排着队来 */
    @Select("SELECT * FROM app_connection WHERE id = #{id} FOR UPDATE")
    AppConnection lock(@Param("id") Long id);

    @Select(WITH_USE + "WHERE c.id = #{id}")
    AppConnection withUse(@Param("id") Long id);

    @Select("SELECT id FROM app_connection WHERE user_id = #{user} AND client_id = #{client} AND device_hash = #{device}")
    Long sameDevice(@Param("user") Long user, @Param("client") String client, @Param("device") String device);

    /** 连着的在前，新的在前 */
    @Select(WITH_USE + "WHERE c.user_id = #{user} ORDER BY c.end_time IS NOT NULL, c.id DESC LIMIT 100")
    List<AppConnection> of(@Param("user") Long user);

    @Select("SELECT id FROM app_connection WHERE user_id = #{user} AND (end_time IS NULL OR end_reason IN ('IDLE', 'AGE'))")
    List<Long> open(@Param("user") Long user);

    @Select("SELECT COUNT(*) FROM app_connection WHERE user_id = #{user} AND end_time IS NULL")
    int live(@Param("user") Long user);

    /** 本人又点了一次“连上”，接着用这一条。名字和第一次连上的时间不动 */
    @Update("UPDATE app_connection SET client_id = #{clientId}, place = #{place}, epoch = #{epoch}, turn = #{turn}, turn_base = #{turnBase}, turn_void = #{turnVoid}, turn_time = #{turnTime}, turn_ip = #{turnIp}, turn_agent = #{turnAgent}, " +
            "approve_time = #{approveTime}, approve_ip = #{approveIp}, warned_for = NULL, end_time = NULL, end_reason = NULL WHERE id = #{id}")
    int again(AppConnection connection);

    @Update("UPDATE app_connection SET turn = #{turn}, turn_base = #{turnBase}, turn_void = #{turnVoid}, turn_time = #{turnTime}, turn_ip = #{turnIp}, turn_agent = #{turnAgent} WHERE id = #{id}")
    int turn(AppConnection connection);

    /** 到期断开的，后来又改密码或点断开，就换成真的断开 */
    @Update("UPDATE app_connection SET end_time = #{now}, end_reason = #{why} WHERE id = #{id} AND (end_time IS NULL OR end_reason IN ('IDLE', 'AGE'))")
    int end(@Param("id") Long id, @Param("why") ConnectionEndEnum why, @Param("now") Date now);

    /** 到期。刚好这时候本人续上了，就不动 */
    @Update("UPDATE app_connection SET end_time = #{now}, end_reason = #{why} WHERE id = #{id} AND end_time IS NULL AND approve_time = #{approved}")
    int lapse(@Param("id") Long id, @Param("why") ConnectionEndEnum why, @Param("approved") Date approved, @Param("now") Date now);

    @Update("UPDATE app_connection SET approve_time = #{now}, approve_ip = #{ip}, warned_for = NULL, end_time = NULL, end_reason = NULL " +
            "WHERE id = #{id} AND (end_time IS NULL OR end_reason IN ('IDLE', 'AGE'))")
    int renew(@Param("id") Long id, @Param("ip") String ip, @Param("now") Date now);

    /** 该到期的，或者把两个时间都往后算几天，就是快到期的 */
    @Select(WITH_USE + "WHERE c.end_time IS NULL AND c.id > #{after} AND (c.approve_time <= #{age} OR " + LAST + " <= #{idle}) ORDER BY c.id LIMIT 200")
    List<AppConnection> due(@Param("idle") Date idle, @Param("age") Date age, @Param("after") Long after);

    /** 几个后端同时来，只有一个能提醒 */
    @Update("UPDATE app_connection SET warned_for = #{due} WHERE id = #{id} AND end_time IS NULL AND warned_for <=> #{before}")
    int warned(@Param("id") Long id, @Param("due") Date due, @Param("before") Date before);

    @Select("SELECT id FROM app_connection WHERE end_time < #{before} LIMIT 500")
    List<Long> old(@Param("before") Date before);

    @Delete("DELETE FROM app_connection WHERE id = #{id} AND end_time < #{before}")
    int remove(@Param("id") Long id, @Param("before") Date before);
}
