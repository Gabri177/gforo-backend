package com.yugao.service.business.token;

import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.token.AccessToken;
import com.yugao.domain.user.User;
import com.yugao.dto.token.NewTokenDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.token.AccessTokenMapper;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.connect.Connections;
import com.yugao.service.business.open.Bookmarks;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.vo.token.TokenVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccessTokensTest {

    private final AccessTokenMapper mapper = mock(AccessTokenMapper.class);
    private final UserHandler users = mock(UserHandler.class);
    private final PermissionHandler permissions = mock(PermissionHandler.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final AccessTokens tokens = new AccessTokens(mapper, users, permissions, mock(ContentGuard.class), redis, transaction, mock(Connections.class), mock(Bookmarks.class));
    private final User owner = new User();

    @BeforeEach
    void setUp() {
        owner.setId(7L);
        owner.setUsername("owner");
        owner.setStatus(StatusEnum.NORMAL);
        when(users.getUser(7L)).thenReturn(owner);
        when(permissions.getPermissionCodesByUserId(7L)).thenReturn(List.of("post:publish"));
        doAnswer(call -> {
            call.<Consumer<Object>>getArgument(0).accept(new SimpleTransactionStatus());
            return null;
        }).when(transaction).executeWithoutResult(any());
    }

    private static NewTokenDTO wanted(Integer days) {
        NewTokenDTO dto = new NewTokenDTO();
        dto.setName(" 工具 ");
        dto.setDays(days);
        dto.setScopes(Set.of(TokenScopeEnum.POST));
        return dto;
    }

    private AccessToken stored() {
        ArgumentCaptor<AccessToken> row = ArgumentCaptor.forClass(AccessToken.class);
        verify(mapper, atLeastOnce()).insert(row.capture());
        return row.getValue();
    }

    @Test
    void onlyTheHashIsKept() {
        TokenVO.Created made = tokens.create(7L, wanted(30));
        assertTrue(made.token().matches("gf_[0-9A-Za-z]{43}"));
        AccessToken row = stored();
        assertEquals(AccessTokens.hash(made.token()), row.getTokenHash());
        assertEquals(64, row.getTokenHash().length());
        assertEquals(made.token().substring(42), row.getHint());
        assertFalse(row.toString().contains(made.token()));
        assertEquals("工具", row.getName());
        assertEquals(30, Math.round((row.getExpireTime().getTime() - row.getCreateTime().getTime()) / 86400_000d));
        tokens.create(7L, wanted(null));
        assertNull(stored().getExpireTime());
    }

    @Test
    void noTwoAreAlike() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++)
            assertTrue(seen.add(tokens.create(7L, wanted(30)).token()));
    }

    @Test
    void tenAreEnough() {
        when(mapper.count(7L)).thenReturn(AccessTokens.MAX);
        assertEquals(ResultCodeEnum.TOKEN_LIMIT, assertThrows(BusinessException.class, () -> tokens.create(7L, wanted(30))).getResultCode());
        verify(mapper, never()).insert(any(AccessToken.class));
    }

    @Test
    void whoIsLetIn() {
        String raw = tokens.create(7L, wanted(30)).token();
        AccessToken row = stored();
        when(mapper.byHash(AccessTokens.hash(raw))).thenReturn(row);
        assertEquals(7L, tokens.authenticate(raw).getId());

        row.setExpireTime(new Date(System.currentTimeMillis() - 1000));
        assertNull(tokens.authenticate(raw), "过期了");
        row.setExpireTime(null);
        for (StatusEnum status : StatusEnum.values()) {
            owner.setStatus(status);
            assertEquals(status == StatusEnum.NORMAL, tokens.authenticate(raw) != null, status.name());
        }
        // 不像令牌的，不用去查数据库
        clearInvocations(mapper);
        for (String wrong : new String[]{null, "", "gf_", raw + "x", raw.substring(1), "gf_" + "!".repeat(43)})
            assertNull(tokens.authenticate(wrong));
        verifyNoInteractions(mapper);
    }

    @Test
    void onlyTheOwnerCanRevoke() {
        AccessToken row = new AccessToken();
        row.setId(3L);
        row.setUserId(7L);
        when(mapper.selectById(3L)).thenReturn(row);
        assertThrows(BusinessException.class, () -> tokens.revoke(8L, 3L));
        verify(mapper, never()).deleteById(any(Long.class));
        tokens.revoke(7L, 3L);
        verify(mapper).deleteById((java.io.Serializable) 3L);
        verify(redis).convertAndSend(RedisKeyConstants.TOKEN_STREAM, "t3");
    }

    /** 通知断开失败了，也已经作废了 */
    @Test
    void redisBeingDownDoesNotKeepItAlive() {
        AccessToken row = new AccessToken();
        row.setId(3L);
        row.setUserId(7L);
        when(mapper.selectById(3L)).thenReturn(row, (AccessToken) null);
        doThrow(new IllegalStateException("redis is down")).when(redis).convertAndSend(any(), any());
        tokens.revoke(7L, 3L);
        assertNull(tokens.recheck(3L));
    }
}
