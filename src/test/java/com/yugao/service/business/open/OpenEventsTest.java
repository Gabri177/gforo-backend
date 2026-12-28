package com.yugao.service.business.open;

import com.yugao.domain.token.AccessToken;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.security.TokenUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 断开以后再来，从哪里接着给。 */
class OpenEventsTest {

    private final OpenMapper mapper = mock(OpenMapper.class);
    private final OpenEvents events = new OpenEvents(mapper, mock(OpenApi.class));

    @BeforeEach
    void setUp() {
        when(mapper.lastMessage()).thenReturn(50_000L);
        when(mapper.lastPost()).thenReturn(30_000L);
        when(mapper.lastReply()).thenReturn(90_000L);
    }

    private static TokenUser with(TokenScopeEnum... scopes) {
        AccessToken token = new AccessToken();
        token.setId(1L);
        token.setScopes(TokenScopeEnum.join(Set.of(scopes)));
        return new TokenUser(7L, "me", token, Set.of());
    }

    /** 很久以前的位置，每连一次就要看几万条回复，一个令牌就能让数据库忙不过来 */
    @Test
    void neverLooksBackFarAndSaysWhatWasLeftOut() {
        long now = System.currentTimeMillis() / 1000 * 1000;
        OpenEvents.Progress progress = events.start(now + ".1.0.0.0");
        assertEquals(now + ".1.30000.28000.88000", progress.place());
        assertEquals(List.of("message", "post", "reply"), progress.skipped(with(TokenScopeEnum.values())));
        // 没有打开的权限，本来就看不到，不用提
        assertEquals(List.of("post", "reply"), progress.skipped(with(TokenScopeEnum.READ)));
        assertEquals(List.of("message"), progress.skipped(with(TokenScopeEnum.MESSAGE)));

        progress = events.start("1000.1.50000.30000.90000");
        assertTrue(progress.place().endsWith(".1.50000.30000.90000"));
        assertEquals(List.of("notification"), progress.skipped(with(TokenScopeEnum.values())));
    }

    @Test
    void aShortBreakLosesNothing() {
        long now = System.currentTimeMillis() / 1000 * 1000 - 60_000;
        OpenEvents.Progress progress = events.start(now + ".5.49990.28000.88000");
        assertEquals(now + ".5.49990.28000.88000", progress.place());
        assertEquals(List.of(), progress.skipped(with(TokenScopeEnum.values())));
        assertEquals(List.of(), events.start(null).skipped(with(TokenScopeEnum.values())));
        assertNull(events.start("1.2.3"));
    }
}
