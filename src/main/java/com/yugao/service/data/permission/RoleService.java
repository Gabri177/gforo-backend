package com.yugao.service.data.permission;

import com.yugao.domain.permission.Role;
import com.yugao.enums.StatusEnum;

import java.util.List;

public interface RoleService {

    /** 普通成员的级别，数字越小权力越大 */
    int MEMBER_LEVEL = 3;

    void addRole(Role role);
    Role getRoleById(Long id);
    void updateRole(Role role);
    String getRoleNameById(Long id);
    List<String> getRoleNamesByIds(List<Long> ids);
    Integer getLowestRoleLevelByIds(List<Long> ids);
    List<Role> getAllRoles();
    Boolean deleteRoleById(Long id);
    Boolean changeRoleStatusById(Long id, StatusEnum status);
}
