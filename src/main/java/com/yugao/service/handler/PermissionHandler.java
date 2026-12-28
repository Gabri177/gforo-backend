package com.yugao.service.handler;

import com.yugao.mapper.permission.UserPowerMapper;
import com.yugao.domain.permission.RolePermission;
import com.yugao.service.data.permission.RolePermissionService;
import com.yugao.service.data.permission.RoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class PermissionHandler {

    private final UserPowerMapper userPowerMapper;
    private final RolePermissionService rolePermissionService;

    public List<String> getPermissionCodesByUserId(Long userId) {
        return userPowerMapper.codes(userId);
    }

    public Boolean updateRolePermission(Long roleId, List<Long> permissionIds) {

        // 1. 删除角色的所有权限
        rolePermissionService.deleteRolePermissionsByRoleId(roleId);
        // 2. 添加角色的所有权限
        if (permissionIds != null && !permissionIds.isEmpty())
            rolePermissionService.addRolePermissions(
                    permissionIds.stream()
                            .map(item -> new RolePermission(roleId, item))
                            .toList()
            );
        return true;
    }

    public Integer getUserRoleLevel(Long userId) {
        Integer level = userPowerMapper.level(userId);
        return level == null ? RoleService.MEMBER_LEVEL : level; // 没有身份的人不能当成最大的
    }
}
