package com.yugao.mapper.permission;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 一个人有哪些权限。每次请求都要查，所以各用一句查完。 */
@Mapper
public interface UserPowerMapper {

    @Select("""
            SELECT p.code FROM user_role ur
            JOIN role_permission rp ON rp.role_id = ur.role_id
            JOIN permission p ON p.id = rp.permission_id
            WHERE ur.user_id = #{user} GROUP BY p.id ORDER BY p.id
            """)
    List<String> codes(@Param("user") Long userId);

    /** 数字越小越大，没有身份的是 null */
    @Select("SELECT MIN(r.level) FROM user_role ur JOIN role r ON r.id = ur.role_id WHERE ur.user_id = #{user}")
    Integer level(@Param("user") Long userId);
}
