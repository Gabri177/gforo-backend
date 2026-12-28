package com.yugao.service.validator;

import com.yugao.util.security.SecurityUtils;
import java.util.Set;
import java.util.HashSet;
import com.yugao.domain.permission.Permission;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.data.permission.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class PermissionValidator {

    private final PermissionService permissionService;

    /** 只能把比自己级别低的权限给别人，不然管理员能把站长才有的权限分出去。 */
    public List<Permission> checkGrantable(List<Long> permissionIds) {
        if (permissionIds == null || permissionIds.isEmpty())
            return List.of();
        Set<Long> wanted = new HashSet<>(permissionIds);
        List<Permission> found = permissionService.getAllPermissions().stream().filter(permission -> wanted.contains(permission.getId())).toList();
        if (found.size() != wanted.size())
            throw new BusinessException(ResultCodeEnum.PERMISSION_NOT_EXISTS);
        if (found.stream().anyMatch(permission -> permission.getLevel() <= SecurityUtils.getUserLevel()))
            throw new BusinessException(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH);
        return found;
    }
}
