package com.yugao.service.business.system;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yugao.domain.permission.Role;
import com.yugao.domain.permission.UserRole;
import com.yugao.domain.user.User;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.permission.RoleMapper;
import com.yugao.mapper.user.UserMapper;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.data.permission.UserRoleService;
import com.yugao.util.security.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;

/**
 * 新装的论坛一个人也没有，还没设置邮箱，也就没人能注册。所以第一次启动时建好站长的账号，密码随机。
 * 密码只写进本地文件，不写进日志。论坛里只要有过人，就什么也不做。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FirstAdmin implements ApplicationRunner {

    static final String USERNAME = "siteadmin";
    /** 不用容易看错的 0 O 1 l I */
    private static final String LETTERS = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 16;

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final UserRoleService userRoleService;
    private final TitleBusinessService titleBusinessService;

    @Value("${gforo.first-login-file:./data/first-login.txt}")
    private String file;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) throws IOException {
        if (userMapper.selectCount(null) > 0)
            return;
        Role owner = roleMapper.selectOne(new LambdaQueryWrapper<Role>().eq(Role::getName, "ROLE_SUPER_ADMIN"));
        if (owner == null) {
            log.warn("There is no ROLE_SUPER_ADMIN role, so the first admin was not created");
            return;
        }
        String password = password();
        User user = new User();
        user.setUsername(USERNAME);
        user.setNickname("站长");
        user.setPassword(PasswordUtil.encode(password));
        user.setEmail("siteadmin@example.com");
        user.setHeaderUrl("/avatars/1.svg");
        user.setExpPoints(0);
        user.setStatus(StatusEnum.NORMAL);
        userMapper.insert(user);
        userRoleService.addUserRole(new UserRole(user.getId(), owner.getId()));
        titleBusinessService.refreshUserExpTitle(user.getId());
        // 文件写不了就整个撤回，不能留下一个谁也不知道密码的站长
        Path path = write(password);
        log.info("Created the first admin. The username and password are in {}", path);
    }

    private static String password() {
        SecureRandom random = new SecureRandom();
        StringBuilder password = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++)
            password.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        return password.toString();
    }

    private Path write(String password) throws IOException {
        Path path = Path.of(file).toAbsolutePath().normalize();
        Files.createDirectories(path.getParent());
        // 先定好只有自己能看，再写密码
        Files.deleteIfExists(path);
        Files.createFile(path);
        if (Files.getFileStore(path).supportsFileAttributeView("posix"))
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        Files.writeString(path, "username: " + USERNAME + "\npassword: " + password + "\n\n登录后到“设置”里改密码和邮箱，然后删掉这个文件。\nChange the password and email in Settings, then delete this file.\n");
        return path;
    }
}
