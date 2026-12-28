package com.yugao.service.business.permission;

import com.yugao.domain.permission.Permission;
import com.yugao.domain.permission.Role;
import com.yugao.dto.permission.AddNewRoleDTO;
import com.yugao.dto.permission.UpdateRolePermissionDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.LoginUser;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.permission.impl.PermissionBusinessServiceImpl;
import com.yugao.service.data.permission.*;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.validator.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 身份和权限开放到后台页面以后，不能让人借它拿到比自己更大的权力。 */
class RoleRulesTest {

    private static final Permission ME = permission(17, "user:info:own", 3), POST = permission(10, "post:publish", 3),
            PIN = permission(67, "post:change-type:board", 2), BRICKS = permission(113, "brick:grant:any", 1), MAIL = permission(112, "system:mail:any", 0);
    private static final List<Permission> ALL = List.of(ME, POST, PIN, BRICKS, MAIL);

    private final RoleService roles = mock(RoleService.class);
    private final UserRoleService people = mock(UserRoleService.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final RolePermissionService links = mock(RolePermissionService.class);
    private final PermissionHandler handler = mock(PermissionHandler.class);
    private final PermissionBusinessServiceImpl service = new PermissionBusinessServiceImpl(roles, mock(VOBuilder.class), mock(UserValidator.class),
            new RoleValidator(roles), mock(BoardValidator.class), people, mock(BoardPosterService.class), handler, permissions,
            new PermissionValidator(permissions), links, mock(EventHandler.class));

    @BeforeEach
    void setUp() {
        when(permissions.getAllPermissions()).thenReturn(ALL);
        when(permissions.getPermissionsByIds(any())).thenAnswer(call -> ALL.stream().filter(p -> call.<List<Long>>getArgument(0).contains(p.getId())).toList());
        when(roles.getAllRoles()).thenReturn(List.of(role(1, "ROLE_USER", 3, 1), role(20, "Editors", 2, 0), role(21, "Helpers", 1, 0)));
        when(roles.getRoleById(1L)).thenReturn(role(1, "ROLE_USER", 3, 1));
        when(roles.getRoleById(20L)).thenReturn(role(20, "Editors", 2, 0));
        when(roles.getRoleById(21L)).thenReturn(role(21, "Helpers", 1, 0));
        when(links.getPermissionIdsByRoleId(any())).thenReturn(List.of());
    }

    @AfterEach
    void signOut() { SecurityContextHolder.clearContext(); }

    @Test
    void anAdminCannotHandOutWhatOnlyTheOwnerHas() {
        as(1);
        refused(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH, () -> service.addNewRole(adding("Mail", 112L)));
        refused(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH, () -> service.addNewRole(adding("Bricks", 113L)));
        refused(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH, () -> service.updateRolePermission(editing(20, "Editors", 10L, 112L)));
        verify(handler, never()).updateRolePermission(any(), any());
    }

    @Test
    void anAdminCannotEditOrDeleteARoleOfTheirOwnRank() {
        as(1);
        refused(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH, () -> service.updateRolePermission(editing(21, "Helpers", 10L)));
        refused(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH, () -> service.deleteRole(21L));
        verify(roles, never()).deleteRoleById(any());
    }

    @Test
    void theRankFollowsTheStrongestPermission() {
        as(0);
        service.addNewRole(adding("Everyday", 10L));
        service.addNewRole(adding("Pins", 10L, 67L));
        service.addNewRole(adding("Gifts", 10L, 113L));
        ArgumentCaptor<Role> added = ArgumentCaptor.forClass(Role.class);
        verify(roles, times(3)).addRole(added.capture());
        assertEquals(List.of(3, 2, 1), added.getAllValues().stream().map(Role::getLevel).toList());
    }

    @Test
    void theBasicsAreAlwaysThere() {
        as(0);
        service.addNewRole(adding("Quiet"));
        verify(handler).updateRolePermission(any(), eq(List.of(17L)));
    }

    @Test
    void savingKeepsWhatTheEditorCannotSee() {
        as(0);
        when(links.getPermissionIdsByRoleId(1L)).thenReturn(List.of(10L, 112L));
        service.updateRolePermission(editing(1, "whatever", 67L));
        verify(handler).updateRolePermission(1L, List.of(67L, 112L, 17L));
        // 自带的身份，名字和级别不变
        verify(roles, never()).updateRole(any());
    }

    @Test
    void builtInRolesStayAndNamesAreUnique() {
        as(0);
        refused(ResultCodeEnum.BUILDIN_ROLE_NOT_MODIFIABLE, () -> service.deleteRole(1L));
        refused(ResultCodeEnum.ROLE_NAME_EXISTS, () -> service.addNewRole(adding(" Editors ")));
        refused(ResultCodeEnum.ROLE_NAME_EXISTS, () -> service.updateRolePermission(editing(20, "Helpers")));
        refused(ResultCodeEnum.ROLE_NOT_EXISTS, () -> service.deleteRole(99L));
        as(1);
        refused(ResultCodeEnum.BUILDIN_ROLE_NOT_MODIFIABLE, () -> service.updateRolePermission(editing(1, "ROLE_USER")));
    }

    @Test
    void deletingARoleTurnsItsPeopleBackIntoMembersFirst() {
        as(0);
        service.deleteRole(20L);
        var order = inOrder(people, roles);
        order.verify(people).fallBackToMember(20L);
        order.verify(people).deleteUserRolesByRoleId(20L);
        order.verify(roles).deleteRoleById(20L);
    }

    private static void refused(ResultCodeEnum code, Runnable call) {
        assertEquals(code, assertThrows(BusinessException.class, call::run).getResultCode());
    }

    private static void as(int level) {
        LoginUser user = new LoginUser(5L, "someone", null, level, "device", List.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    private static AddNewRoleDTO adding(String name, Long... ids) {
        AddNewRoleDTO dto = new AddNewRoleDTO();
        dto.setRoleName(name);
        dto.setPermissionIds(List.of(ids));
        return dto;
    }

    private static UpdateRolePermissionDTO editing(long id, String name, Long... ids) {
        UpdateRolePermissionDTO dto = new UpdateRolePermissionDTO();
        dto.setRoleId(id);
        dto.setRoleName(name);
        dto.setPermissionIds(List.of(ids));
        return dto;
    }

    private static Role role(long id, String name, int level, int buildin) {
        Role role = new Role();
        role.setId(id);
        role.setName(name);
        role.setLevel(level);
        role.setBuildin(buildin);
        return role;
    }

    private static Permission permission(long id, String code, int level) {
        Permission permission = new Permission();
        permission.setId(id);
        permission.setCode(code);
        permission.setLevel(level);
        return permission;
    }
}
