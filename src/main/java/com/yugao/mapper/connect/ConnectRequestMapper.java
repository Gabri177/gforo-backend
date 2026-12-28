package com.yugao.mapper.connect;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.connect.ConnectRequest;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

/** 每一步都是有条件的更新，两边同时来只有一边算数。 */
@Mapper
public interface ConnectRequestMapper extends BaseMapper<ConnectRequest> {

    @Select("SELECT * FROM connect_request WHERE ask_hash = #{hash}")
    ConnectRequest byAsk(@Param("hash") String hash);

    @Select("SELECT * FROM connect_request WHERE secret_hash = #{hash}")
    ConnectRequest bySecret(@Param("hash") String hash);

    /** 命令行的 device_code 早就有了，agent 的 code 这时候才给 */
    @Update("UPDATE connect_request SET status = 'APPROVED', user_id = #{user}, scopes = #{scopes}, connection_id = #{connection}, " +
            "secret_hash = COALESCE(#{secret}, secret_hash), expire_time = #{until} WHERE id = #{id} AND status = 'WAITING' AND expire_time > #{now}")
    int approve(@Param("id") Long id, @Param("user") Long user, @Param("scopes") String scopes, @Param("connection") Long connection,
                @Param("secret") String secret, @Param("until") Date until, @Param("now") Date now);

    @Update("UPDATE connect_request SET status = 'DENIED', user_id = #{user} WHERE id = #{id} AND status = 'WAITING' AND expire_time > #{now}")
    int deny(@Param("id") Long id, @Param("user") Long user, @Param("now") Date now);

    @Update("UPDATE connect_request SET status = 'USED' WHERE id = #{id} AND status = 'APPROVED' AND expire_time > #{now}")
    int use(@Param("id") Long id, @Param("now") Date now);

    @Update("UPDATE connect_request SET connection_id = #{connection} WHERE id = #{id}")
    int became(@Param("id") Long id, @Param("connection") Long connection);

    /** 隔够了才算一次 */
    @Update("UPDATE connect_request SET poll_time = #{now} WHERE id = #{id} AND (poll_time IS NULL OR poll_time <= #{now} - INTERVAL (poll_seconds * 1000 - 500) * 1000 MICROSECOND)")
    int poll(@Param("id") Long id, @Param("now") Date now);

    @Update("UPDATE connect_request SET poll_time = #{now}, poll_seconds = LEAST(poll_seconds + 5, 60) WHERE id = #{id}")
    int slowDown(@Param("id") Long id, @Param("now") Date now);

    /** 点了“连上”还没用掉的，也一起作废 */
    @Delete("DELETE FROM connect_request WHERE user_id = #{user} AND status <> 'USED'")
    int drop(@Param("user") Long user);

    @Delete("DELETE FROM connect_request WHERE expire_time < #{before} LIMIT 5000")
    int clean(@Param("before") Date before);
}
