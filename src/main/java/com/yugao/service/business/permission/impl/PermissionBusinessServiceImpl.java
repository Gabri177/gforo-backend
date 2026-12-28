package com.yugao.service.business.permission.impl;

import com.yugao.service.business.moderation.AdminNote;
import java.util.stream.Stream;
import java.util.Set;
import com.yugao.domain.permission.Permission;
import com.yugao.converter.PermissionConverter;
import com.yugao.converter.RoleConverter;
import com.yugao.domain.permission.BoardPoster;
import com.yugao.domain.permission.Role;
import com.yugao.domain.permission.UserRole;
import com.yugao.dto.permission.AddNewRoleDTO;
import com.yugao.dto.permission.UpdateRolePermissionDTO;
import com.yugao.dto.permission.UpdateUserRoleDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.permission.PermissionBusinessService;
import com.yugao.service.data.permission.*;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.validator.BoardValidator;
import com.yugao.service.validator.PermissionValidator;
import com.yugao.service.validator.RoleValidator;
import com.yugao.service.validator.UserValidator;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.auth.RoleDetailItemVO;
import com.yugao.vo.auth.RoleDetailsVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PermissionBusinessServiceImpl implements PermissionBusinessService {

    private static final Set<String> BASICS = Set.of("user:info:own", "user:posts", "user:comments", "title:list:own",
            "notification:all:own", "notification:unread:own", "notification:read:own", "notification:mark-read-all:own", "notification:mark-read-system:own");

    private final RoleService roleService;
    private final VOBuilder voBuilder;
    private final UserValidator userValidator;
    private final RoleValidator roleValidator;
    private final BoardValidator boardValidator;
    private final UserRoleService userRoleService;
    private final BoardPosterService boardPosterService;
    private final PermissionHandler permissionHandler;
    private final PermissionService permissionService;
    private final PermissionValidator permissionValidator;
    private final RolePermissionService rolePermissionService;
    private final EventHandler eventHandler;

    @Override
    public ResponseEntity<ResultFormat> getRoleDetailList(){

        Integer roleLevel = SecurityUtils.getUserLevel();
        RoleDetailsVO roleDetailsVO = new RoleDetailsVO();
        List<Role> roles = roleService.getAllRoles()
                .stream()
                .filter(role -> role.getLevel() > roleLevel)
                .toList();
        List<RoleDetailItemVO> roleDetailItemVOS = roles.stream()
                .map(voBuilder::buildRoleDetailItemVO)
                .toList();
        roleDetailsVO.setRoleDetailsList(roleDetailItemVOS);
        roleDetailsVO.setPermissionsList(
                permissionService.getAllPermissions()
                        .stream()
                        .map(PermissionConverter::toSimplePermissionVO)
                        .filter(pms -> pms.getLevel() > roleLevel)
                        .toList()
        );
        return ResultResponse.success(roleDetailsVO);
    }

    @Transactional
    @Override
    public ResponseEntity<ResultFormat> updateUserRole(UpdateUserRoleDTO updateUserRoleDTO) {

        // 1. 校验被更新的用户是否存在
        AdminNote.about(userValidator.validateUserIdExists(updateUserRoleDTO.getUserId()));
        roleValidator.checkLevel(permissionHandler.getUserRoleLevel(updateUserRoleDTO.getUserId()));
        // 2. 校验被更新的角色是否存在
        roleValidator.checkRoleIds(updateUserRoleDTO.getRoleIds());
        roleValidator.checkAssignable(updateUserRoleDTO.getRoleIds());
        // 3. 如果boardId存在 则校验boardId是否存在
        if (updateUserRoleDTO.getBoardIds() != null && !updateUserRoleDTO.getBoardIds().isEmpty())
            boardValidator.checkBoardIds(updateUserRoleDTO.getBoardIds());
        AdminNote.add("before", roleNames(userRoleService.getRoleIdsByUserId(updateUserRoleDTO.getUserId())));
        AdminNote.add("after", roleNames(updateUserRoleDTO.getRoleIds()));
        // 4. 更新用户角色 user_role board_poster
        userRoleService.deleteUserRolesByUserId(updateUserRoleDTO.getUserId());
        userRoleService.addUserRoles(updateUserRoleDTO.getRoleIds()
                .stream()
                .map(item -> new UserRole(updateUserRoleDTO.getUserId(), item))
                .toList()
        );
        if (updateUserRoleDTO.getBoardIds() != null) {
            boardPosterService.deleteBoardPosterByUserId(updateUserRoleDTO.getUserId());
            boardPosterService.addBoardPosters(updateUserRoleDTO.getBoardIds()
                    .stream()
                    .map(item -> new BoardPoster(updateUserRoleDTO.getUserId(), item))
                    .toList()
            );
        }
        eventHandler.notifyRefreshUserInfo(updateUserRoleDTO.getUserId());
        return ResultResponse.success(null);
    }

    @Transactional
    @Override
    public ResponseEntity<ResultFormat> updateRolePermission(UpdateRolePermissionDTO dto) {

        Role role = roleValidator.checkRoleId(dto.getRoleId());
        AdminNote.about(Integer.valueOf(1).equals(role.getBuildin()) ? role.getName() : dto.getRoleName().trim());
        // 看的是它现在的级别，不是传上来的
        roleValidator.checkLevel(role.getLevel());
        List<Permission> chosen = permissionValidator.checkGrantable(dto.getPermissionIds());
        // 自己看不到的权限，页面上勾不了，也就不能因为保存了一次就没了
        List<Permission> hidden = permissionService.getPermissionsByIds(rolePermissionService.getPermissionIdsByRoleId(role.getId()))
                .stream().filter(permission -> permission.getLevel() <= SecurityUtils.getUserLevel()).toList();

        // 自带的身份，名字和级别别处要用，只能改能做什么
        if (!Integer.valueOf(1).equals(role.getBuildin())) {
            if (!role.getName().equals(dto.getRoleName().trim()))
                roleValidator.checkRoleName(dto.getRoleName().trim());
            role.setName(dto.getRoleName().trim());
            role.setDescription(dto.getRoleDescription() == null ? "" : dto.getRoleDescription().trim());
            role.setLevel(levelOf(chosen));
            roleService.updateRole(role);
        }
        permissionHandler.updateRolePermission(role.getId(), withBasics(Stream.concat(chosen.stream(), hidden.stream())));
        return ResultResponse.success(null);
    }

    @Transactional
    @Override
    public ResponseEntity<ResultFormat> addNewRole(AddNewRoleDTO dto) {

        AdminNote.about(dto.getRoleName().trim());
        roleValidator.checkRoleName(dto.getRoleName().trim());
        List<Permission> chosen = permissionValidator.checkGrantable(dto.getPermissionIds());
        Role role = RoleConverter.toRole(dto);
        role.setLevel(levelOf(chosen));
        roleValidator.checkLevel(role.getLevel());
        roleService.addRole(role);
        permissionHandler.updateRolePermission(role.getId(), withBasics(chosen.stream()));
        return ResultResponse.success(null);
    }

    @Transactional
    @Override
    public ResponseEntity<ResultFormat> deleteRole(Long id) {

        Role role = roleValidator.checkRoleId(id);
        AdminNote.about(role.getName());
        if (Integer.valueOf(1).equals(role.getBuildin()))
            throw new BusinessException(ResultCodeEnum.BUILDIN_ROLE_NOT_MODIFIABLE);
        roleValidator.checkLevel(role.getLevel());
        // 只有这一个身份的人退回普通成员，不然他们什么都不能做，也没有人管得了
        userRoleService.fallBackToMember(id);
        rolePermissionService.deleteRolePermissionsByRoleId(id);
        userRoleService.deleteUserRolesByRoleId(id);
        roleService.deleteRoleById(id);
        return ResultResponse.success(null);
    }

    private List<String> roleNames(List<Long> ids) {
        return roleService.getAllRoles().stream().filter(role -> ids.contains(role.getId())).map(Role::getName).toList();
    }

    /** 数字越小权力越大。身份有多大，看它最大的那个权限，不由人填。 */
    private static int levelOf(List<Permission> permissions) {
        return permissions.stream().mapToInt(Permission::getLevel).min().orElse(RoleService.MEMBER_LEVEL);
    }

    /** 少了这几个，登录后连自己是谁、有没有通知都看不到。 */
    private List<Long> withBasics(Stream<Permission> permissions) {
        return Stream.concat(permissions, permissionService.getAllPermissions().stream().filter(permission -> BASICS.contains(permission.getCode())))
                .map(Permission::getId).distinct().toList();
    }
}
