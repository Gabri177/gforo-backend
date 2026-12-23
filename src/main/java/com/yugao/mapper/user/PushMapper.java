package com.yugao.mapper.user;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
public interface PushMapper {

    record Row(Long id, Long userId, String endpoint, String p256dh, String auth, String lang) {}

    @Insert("INSERT INTO push_subscription (user_id, endpoint_hash, endpoint, p256dh, auth, lang) " +
            "VALUES (#{user}, SHA2(#{endpoint}, 256), #{endpoint}, #{p256dh}, #{auth}, #{lang}) " +
            "ON DUPLICATE KEY UPDATE user_id = VALUES(user_id), p256dh = VALUES(p256dh), auth = VALUES(auth), lang = VALUES(lang), create_time = NOW()")
    void save(@Param("user") Long user, @Param("endpoint") String endpoint, @Param("p256dh") String p256dh, @Param("auth") String auth, @Param("lang") String lang);

    @Select("SELECT id, user_id AS userId, endpoint, p256dh, auth, lang FROM push_subscription WHERE user_id = #{user} ORDER BY create_time DESC, id DESC LIMIT 10")
    List<Row> of(@Param("user") Long user);

    @Delete("DELETE FROM push_subscription WHERE id = #{id}")
    void deleteById(@Param("id") Long id);

    @Delete("DELETE FROM push_subscription WHERE user_id = #{user} AND endpoint_hash = SHA2(#{endpoint}, 256)")
    void delete(@Param("user") Long user, @Param("endpoint") String endpoint);

    @Delete("DELETE FROM push_subscription WHERE user_id = #{user}")
    void deleteAll(@Param("user") Long user);
}
