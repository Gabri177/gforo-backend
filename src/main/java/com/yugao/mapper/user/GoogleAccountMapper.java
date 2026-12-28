package com.yugao.mapper.user;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 哪个论坛账号连着哪个谷歌账号。 */
@Mapper
public interface GoogleAccountMapper {

    @Select("SELECT user_id FROM user_google WHERE google_id = #{googleId}")
    Long userOf(@Param("googleId") String googleId);

    @Select("SELECT email FROM user_google WHERE user_id = #{user}")
    String emailOf(@Param("user") Long user);

    @Insert("INSERT INTO user_google (user_id, google_id, email) VALUES (#{user}, #{googleId}, #{email})")
    void link(@Param("user") Long user, @Param("googleId") String googleId, @Param("email") String email);

    @Update("UPDATE user_google SET email = #{email} WHERE google_id = #{googleId} AND email <> #{email}")
    void updateEmail(@Param("googleId") String googleId, @Param("email") String email);

    @Delete("DELETE FROM user_google WHERE user_id = #{user}")
    void unlink(@Param("user") Long user);
}
