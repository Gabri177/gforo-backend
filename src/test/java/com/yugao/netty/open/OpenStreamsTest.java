package com.yugao.netty.open;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.token.AccessToken;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.security.TokenUser;
import com.yugao.service.business.open.OpenApi;
import com.yugao.service.business.open.OpenEvents;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.limiter.Limits;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.util.Set;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class OpenStreamsTest {

    private final AccessTokens tokens = mock(AccessTokens.class);
    private final Limits limits = mock(Limits.class);
    private final OpenMapper mapper = mock(OpenMapper.class);
    private final OpenStreams streams = new OpenStreams(new OpenEvents(mapper, mock(OpenApi.class)), tokens, limits, new ObjectMapper(), mock(RedisMessageListenerContainer.class));
    private TokenUser user;

    @BeforeEach
    void setUp() {
        AccessToken token = new AccessToken();
        token.setId(9L);
        token.setName("小助手");
        token.setScopes(TokenScopeEnum.join(Set.of(TokenScopeEnum.READ)));
        user = new TokenUser(7L, "me", token, Set.of());
        when(tokens.authenticate(anyString())).thenReturn(user);
        when(tokens.recheck(any())).thenReturn(user);
        when(limits.openStream(9L)).thenReturn(true);
    }

    @AfterEach
    void stop() {
        streams.stop();
    }

    /** 别的线程里写的，要等一下，再让这条通道自己动一动 */
    private static Object next(EmbeddedChannel channel) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            channel.runPendingTasks();
            Object said = channel.readOutbound();
            if (said != null)
                return said;
            Thread.sleep(10);
        }
        return fail("nothing was said");
    }

    private static void closedWith(int code, String reason, EmbeddedChannel channel) throws InterruptedException {
        CloseWebSocketFrame frame = assertInstanceOf(CloseWebSocketFrame.class, next(channel));
        assertEquals(code, frame.statusCode());
        assertEquals(reason, frame.reasonText());
    }

    @Test
    void connectingOverAndOverIsStoppedBeforeTheDatabaseIsAsked() throws Exception {
        when(limits.openStream(9L)).thenReturn(false);
        EmbeddedChannel channel = new EmbeddedChannel();
        streams.join(channel, "gf_x", "0.0.0.0.0", "1.2.3.4");
        closedWith(4429, "rate_limited", channel);
        verifyNoInteractions(mapper);
        verify(tokens, never()).used(any(), any());
    }

    @Test
    void withoutRedisPeopleCanStillConnect() throws Exception {
        when(limits.openStream(9L)).thenThrow(new RedisConnectionFailureException("gone"));
        EmbeddedChannel channel = new EmbeddedChannel();
        streams.join(channel, "gf_x", null, "1.2.3.4");
        assertInstanceOf(TextWebSocketFrame.class, next(channel));
    }

    @Test
    void readySaysWhatWasLeftOut() throws Exception {
        when(mapper.lastReply()).thenReturn(50_000L);
        EmbeddedChannel channel = new EmbeddedChannel();
        streams.join(channel, "gf_x", System.currentTimeMillis() + ".0.0.0.0", "1.2.3.4");
        JsonNode ready = new ObjectMapper().readTree(assertInstanceOf(TextWebSocketFrame.class, next(channel)).text());
        assertEquals("ready", ready.path("type").asText());
        assertEquals("[\"reply\"]", ready.at("/data/skipped").toString());
        assertEquals("小助手", ready.at("/data/token").asText());
    }

    /** 只连着听的令牌，也要让主人看到有人在用 */
    @Test
    void listeningCountsAsUsingTheToken() throws Exception {
        EmbeddedChannel channel = new EmbeddedChannel();
        streams.join(channel, "gf_x", null, "1.2.3.4");
        next(channel);
        verify(tokens, timeout(2000).times(1)).used(user, "1.2.3.4");
        streams.beat();
        verify(tokens, after(200).times(1)).used(any(), any());
        streams.open().forEach(stream -> stream.usedAt -= 6 * 60_000);
        streams.beat();
        verify(tokens, timeout(2000).times(2)).used(user, "1.2.3.4");
    }

    @Test
    void aLongQueueIsTurnedAwayAtOnce() throws Exception {
        CountDownLatch slow = new CountDownLatch(1);
        when(tokens.authenticate(anyString())).thenAnswer(call -> {
            slow.await();
            return null;
        });
        for (int i = 0; i < 4 + 200; i++)
            streams.join(new EmbeddedChannel(), "gf_x", null, "1.2.3.4");
        Thread.sleep(100);
        for (int i = 0; i < 4; i++)
            streams.join(new EmbeddedChannel(), "gf_x", null, "1.2.3.4");
        EmbeddedChannel late = new EmbeddedChannel();
        streams.join(late, "gf_x", null, "1.2.3.4");
        closedWith(1013, "server_busy", late);
        slow.countDown();
    }
}
