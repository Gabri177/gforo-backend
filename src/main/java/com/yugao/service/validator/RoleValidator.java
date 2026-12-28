package com.yugao.service.validator;

import com.yugao.domain.permission.Role;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.LoginUser;
import com.yugao.service.data.permission.RoleService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RoleValidator {

    private final RoleService roleService;

    public void checkRoleIds(List<Long> roleIds) {
        List<Long> allRoleIds = roleService.getAllRoles()
                .stream()
                .map(Role::getId)
                .toList();
        if (!allRoleIds.containsAll(roleIds))
            throw new BusinessException(ResultCodeEnum.ROLE_NOT_EXISTS);
    }

    /** 只能把比自己低的身份给别人，不然管理员能把任何人变成站长。 */
    public void checkAssignable(List<Long> roleIds) {

        if (roleIds.isEmpty())
            throw new BusinessException(ResultCodeEnum.ROLE_NOT_EXISTS);
        for (Role role : roleService.getAllRoles())
            if (roleIds.contains(role.getId()))
                checkLevel(role.getLevel());
    }

    public Role checkRoleId (Long roleId) {

        LoginUser loginUser = SecurityUtils.getLoginUser();
        Role role = roleService.getRoleById(roleId);
        if (role == null)
            throw new BusinessException(ResultCodeEnum.ROLE_NOT_EXISTS);
        if (loginUser.getIsAdmin() && Integer.valueOf(1).equals(role.getBuildin()))
            throw new BusinessException(ResultCodeEnum.BUILDIN_ROLE_NOT_MODIFIABLE);
        return role;
    }

    public void checkRoleName(String roleName){

        List<Role> allRoles = roleService.getAllRoles();
        long repeatCount = allRoles.stream()
                .filter(role -> role.getName().equals(roleName))
                .count();
        if (repeatCount > 0)
            throw new BusinessException(ResultCodeEnum.ROLE_NAME_EXISTS);
    }


    // level 越小权限越高  检查目标权限是不是比当前用户权限高
    public void checkLevel(Integer tarLev) {

        Integer curlev = SecurityUtils.getUserLevel();
        if (tarLev <= curlev)
            throw new BusinessException(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH);
    }
}
