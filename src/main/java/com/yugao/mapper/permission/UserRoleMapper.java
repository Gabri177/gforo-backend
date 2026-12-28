package com.yugao.mapper.permission;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Insert;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.permission.UserRole;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserRoleMapper extends BaseMapper<UserRole> {

    @Insert("""
        INSERT INTO user_role (user_id, role_id)
        SELECT ur.user_id, #{fallback} FROM user_role ur
        WHERE ur.role_id = #{roleId}
          AND NOT EXISTS (SELECT 1 FROM user_role other WHERE other.user_id = ur.user_id AND other.role_id != #{roleId})
    """)
    void fallBack(@Param("roleId") Long roleId, @Param("fallback") Long fallback);

    @Select("SELECT COUNT(*) FROM user_role ur JOIN user u ON u.id = ur.user_id WHERE ur.role_id = #{roleId}")
    Long countPeople(@Param("roleId") Long roleId);
}
