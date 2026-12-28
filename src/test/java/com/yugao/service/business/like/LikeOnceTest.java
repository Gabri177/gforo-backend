package com.yugao.service.business.like;

import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.LikeTypeEnum;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.service.business.like.impl.LikeServiceImpl;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.limiter.Limits;
import com.yugao.util.security.SecurityUtils;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.yugao.constants.RedisKeyConstants.buildLikeKeyWithTargetId;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 同一个人同时点很多次赞，数目也只能是 0 或 1，不能多也不能变成负的。 */
class LikeOnceTest {

    private final Map<String, String> kept = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> counts = new ConcurrentHashMap<>();
    private final RedisService redis = mock(RedisService.class, withSettings().stubOnly());
    private final DiscussPostService posts = mock(DiscussPostService.class, withSettings().stubOnly());
    private final TitleBusinessService exp = mock(TitleBusinessService.class);

    private LikeServiceImpl likes() throws Exception {
        doAnswer(call -> kept.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null).when(redis).setIfAbsent(any(), any());
        doAnswer(call -> kept.remove((String) call.getArgument(0)) != null).when(redis).remove(any());
        doAnswer(call -> counts.computeIfAbsent(call.getArgument(0), key -> new AtomicInteger()).addAndGet(call.getArgument(1))).when(redis).increment(any(), anyInt());
        DiscussPost post = new DiscussPost();
        post.setId(10L);
        post.setUserId(7L);
        when(posts.getDiscussPostById(10L)).thenReturn(post);
        List<Object> known = List.of(redis, posts, exp, mock(Anonymity.class), mock(EventHandler.class), mock(BrickReward.class), mock(Limits.class), mock(CommentService.class));
        Constructor<?> constructor = LikeServiceImpl.class.getDeclaredConstructors()[0];
        return (LikeServiceImpl) constructor.newInstance(Arrays.stream(constructor.getParameterTypes())
                .map(need -> known.stream().filter(need::isInstance).findFirst().orElseGet(() -> mock(need))).toArray());
    }

    @Test
    void manyClicksAtOnceNeverCountTwice() throws Exception {
        LikeServiceImpl likes = likes();
        String onPost = buildLikeKeyWithTargetId(10L, LikeTypeEnum.POST), received = buildLikeKeyWithTargetId(7L, LikeTypeEnum.USER);
        try (ExecutorService many = Executors.newFixedThreadPool(8)) {
            for (int round = 0; round < 60; round++) {
                CyclicBarrier together = new CyclicBarrier(8);
                List<Future<?>> all = new java.util.ArrayList<>();
                for (int i = 0; i < 8; i++)
                    all.add(many.submit(() -> {
                        try (MockedStatic<SecurityUtils> login = mockStatic(SecurityUtils.class)) {
                            login.when(SecurityUtils::mustGetLoginUserId).thenReturn(1L);
                            together.await();
                            likes.likePost(10L);
                        }
                        return null;
                    }));
                for (Future<?> one : all)
                    one.get(10, TimeUnit.SECONDS);
                int now = counts.get(onPost).get();
                assertEquals(kept.size(), now, "round " + round);
                assertTrue(now == 0 || now == 1);
                assertEquals(now, counts.get(received).get());
            }
        }
    }

    @Test
    void theSecondClickTakesItBack() throws Exception {
        LikeServiceImpl likes = likes();
        try (MockedStatic<SecurityUtils> login = mockStatic(SecurityUtils.class)) {
            login.when(SecurityUtils::mustGetLoginUserId).thenReturn(1L);
            likes.likePost(10L);
            verify(exp).addExp(eq(7L), eq(1), any(), any(), eq(10L));
            likes.likePost(10L);
            verify(exp).subtractExp(eq(7L), eq(1), any(), any(), eq(10L));
        }
        assertEquals(0, counts.get(buildLikeKeyWithTargetId(10L, LikeTypeEnum.POST)).get());
    }
}
