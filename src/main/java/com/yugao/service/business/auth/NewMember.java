package com.yugao.service.business.auth;

import com.yugao.domain.permission.UserRole;
import com.yugao.domain.user.User;
import com.yugao.enums.RoleEnum;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.data.permission.UserRoleService;
import com.yugao.service.data.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 新来的人真正有了账号：存下来，给普通成员的身份和第一个称号。 */
@Component
@RequiredArgsConstructor
public class NewMember {

    private final UserService userService;
    private final UserRoleService userRoleService;
    private final TitleBusinessService titleBusinessService;

    @Transactional
    public void join(User user) {
        userService.addUser(user);
        userRoleService.addUserRole(new UserRole(user.getId(), RoleEnum.ROLE_USER.getCode()));
        titleBusinessService.refreshUserExpTitle(user.getId());
    }
}
