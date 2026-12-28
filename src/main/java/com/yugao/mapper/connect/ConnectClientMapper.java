package com.yugao.mapper.connect;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.connect.ConnectClient;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface ConnectClientMapper extends BaseMapper<ConnectClient> {

    @Insert("INSERT INTO connect_client (id, name, redirect_uris, create_time, used_time, fresh_until) VALUES (#{id}, #{name}, #{redirectUris}, #{createTime}, #{usedTime}, #{freshUntil}) " +
            "ON DUPLICATE KEY UPDATE name = VALUES(name), redirect_uris = VALUES(redirect_uris), fresh_until = VALUES(fresh_until)")
    int save(ConnectClient client);

    @Update("UPDATE connect_client SET used_time = #{now} WHERE id = #{id}")
    int used(@Param("id") String id, @Param("now") Date now);

    /** 很久没人用，也没有哪条连接是它的 */
    @Delete("DELETE FROM connect_client WHERE used_time < #{before} AND NOT EXISTS (SELECT 1 FROM app_connection c WHERE c.client_id = connect_client.id) LIMIT 1000")
    int clean(@Param("before") Date before);
}
