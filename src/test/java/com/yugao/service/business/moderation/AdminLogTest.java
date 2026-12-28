package com.yugao.service.business.moderation;

import com.yugao.aspect.AdminLogAspect;
import com.yugao.aspect.Logged;
import com.yugao.domain.moderation.AdminLog;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.AdminActionEnum;
import com.yugao.mapper.moderation.AdminLogMapper;
import com.yugao.security.LoginUser;
import com.yugao.service.data.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行 */
class AdminLogTest {

    /** 不改任何东西，不用记 */
    private static final Set<String> NOT_RECORDED = Set.of("AdminMailSettingController.sendTestMail", "AdminUploadController.check");

    private final AdminLogMapper table = mock(AdminLogMapper.class);

    @BeforeEach
    void signIn() {
        LoginUser me = new LoginUser(3L, "admin", null, 1, "device", List.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(me, null, me.getAuthorities()));
    }

    @AfterEach
    void signOut() { SecurityContextHolder.clearContext(); }

    /** 以后加了新的管理接口，忘了记录，这里就会失败 */
    @Test
    void everyAdminChangeIsRecorded() throws Exception {
        List<String> missing = new ArrayList<>();
        Map<AdminActionEnum, String> used = new EnumMap<>(AdminActionEnum.class);
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        for (var found : scanner.findCandidateComponents("com.yugao.controller")) {
            Class<?> controller = Class.forName(found.getBeanClassName());
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null)
                    continue;
                String name = controller.getSimpleName() + "." + method.getName();
                Logged logged = method.getAnnotation(Logged.class);
                if (logged != null)
                    assertNull(used.put(logged.value(), name), "两个接口用了同一个 " + logged.value());
                PreAuthorize rule = Optional.ofNullable(method.getAnnotation(PreAuthorize.class)).orElse(controller.getAnnotation(PreAuthorize.class));
                boolean admin = rule != null && (rule.value().contains(":any'") || rule.value().contains(":board'"));
                boolean changes = !List.of(mapping.method()).contains(RequestMethod.GET);
                if (admin && changes && logged == null && !NOT_RECORDED.contains(name))
                    missing.add(name);
            }
        }
        assertEquals(List.of(), missing);
        assertEquals(EnumSet.allOf(AdminActionEnum.class), used.keySet());
    }

    static class Actions {
        @Logged(AdminActionEnum.POST_DELETE)
        public String delete(DiscussPost post) {
            AdminNote.about(post);
            AdminNote.add("reason", " 广告 ");
            AdminNote.add("note", "  ");
            return "done";
        }

        @Logged(AdminActionEnum.POST_LOCK)
        public void nothingChanged() { AdminNote.skip(); }

        @Logged(AdminActionEnum.POST_RESTORE)
        public void fails(DiscussPost post) {
            AdminNote.about(post);
            throw new IllegalStateException("no");
        }
    }

    private Actions actions() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new Actions());
        factory.setProxyTargetClass(true);
        factory.addAspect(new AdminLogAspect(new AdminLogService(table, mock(UserService.class))));
        return factory.getProxy();
    }

    private static DiscussPost post() {
        DiscussPost post = new DiscussPost();
        post.setId(9L);
        post.setTitle("便宜卖");
        return post;
    }

    @Test
    void whoDidWhatToWhichPost() {
        assertEquals("done", actions().delete(post()));
        ArgumentCaptor<AdminLog> row = ArgumentCaptor.forClass(AdminLog.class);
        verify(table).insert(row.capture());
        AdminLog log = row.getValue();
        assertEquals(List.of(3L, AdminActionEnum.POST_DELETE, AdminActionEnum.Kind.CONTENT, "POST", 9L, "便宜卖", "{\"reason\":\"广告\"}"),
                List.of(log.getActorId(), log.getAction(), log.getKind(), log.getTargetType(), log.getTargetId(), log.getTargetName(), log.getDetail()));
        assertNotNull(log.getCreateTime());
    }

    @Test
    void onlyWhatReallyHappenedIsRecorded() {
        Actions actions = actions();
        actions.nothingChanged();
        assertThrows(IllegalStateException.class, () -> actions.fails(post()));
        verifyNoInteractions(table);
        // 上一次写了一半的，不能混进后面的记录
        AdminNote.about("没有人在记");
        assertNull(AdminNote.open().getTargetName());
        AdminNote.close();
    }

    @Test
    void theActionStillSucceedsWhenItCannotBeRecorded() {
        when(table.insert(any(AdminLog.class))).thenThrow(new IllegalStateException("database is down"));
        assertEquals("done", actions().delete(post()));
    }

    @Test
    void longTextIsCutWithoutBreakingAnEmoji() {
        AdminNote note = AdminNote.open();
        AdminNote.about("a".repeat(199) + "🧱🧱");
        AdminNote.add("note", "b".repeat(500));
        AdminNote.close();
        assertEquals("a".repeat(199), note.getTargetName());
        assertEquals("b".repeat(300), note.getDetail().get("note"));
    }
}
