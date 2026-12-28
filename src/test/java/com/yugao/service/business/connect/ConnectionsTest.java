package com.yugao.service.business.connect;

import com.yugao.domain.connect.AppConnection;
import com.yugao.domain.token.AccessToken;
import com.yugao.domain.user.User;
import com.yugao.enums.ConnectionEndEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.connect.ConnectClientMapper;
import com.yugao.mapper.connect.ConnectRequestMapper;
import com.yugao.mapper.connect.ConnectionMapper;
import com.yugao.mapper.token.AccessTokenMapper;
import com.yugao.service.business.open.Bookmarks;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.handler.UserHandler;
import com.yugao.util.security.SecretCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 刷新的规则。时间都往回拨，不用真的等。 */
class ConnectionsTest {

    private static final Connections.From HOME = Connections.From.of("203.0.113.7", "node", true), CAFE = Connections.From.of("198.51.100.9", "node", true);
    private static final String SITE = "https://forum.example";

    private static final String AGENT = "gc_agent";

    @TempDir
    Path folder;
    private final ConnectionMapper mapper = mock(ConnectionMapper.class);
    private final AccessTokenMapper tokens = mock(AccessTokenMapper.class);
    private final ConnectSettings settings = mock(ConnectSettings.class);
    private final ConnectNotifier notifier = mock(ConnectNotifier.class);
    private final UserHandler users = mock(UserHandler.class);
    private final Bookmarks bookmarks = mock(Bookmarks.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final AppConnection connection = new AppConnection();
    private final AccessToken token = new AccessToken();
    private ConnectionKeys keys;
    private Connections connections;

    @BeforeEach
    void setUp() {
        keys = new ConnectionKeys(new SecretCipher(folder.resolve("key").toString()));
        connections = new Connections(mapper, mock(ConnectRequestMapper.class), mock(ConnectClientMapper.class), tokens, keys, settings, notifier, users, bookmarks, mock(StringRedisTemplate.class), transaction);
        when(transaction.execute(any())).thenAnswer(call -> call.<TransactionCallback<Object>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
        when(settings.periods()).thenReturn(new ConnectSettings.Periods(Duration.ofDays(30), Duration.ofDays(180)));
        User owner = new User();
        owner.setId(7L);
        owner.setStatus(StatusEnum.NORMAL);
        when(users.getUser(7L)).thenReturn(owner);
        connection.setId(5L);
        connection.setUserId(7L);
        connection.setClientId("gforo-cli");
        connection.setEpoch(0);
        connection.setTurn(4);
        connection.setTurnBase(3);
        connection.setApproveTime(ago(Duration.ofDays(1)));
        connection.setTurnTime(ago(Duration.ofMinutes(20)));
        connection.setTurnIp(HOME.ip());
        connection.setTurnAgent(HOME.agent());
        token.setId(50L);
        token.setConnectionId(5L);
        token.setScopes("read");
        token.setExpireTime(ago(Duration.ofMinutes(-40)));
        token.setUnused(false);
        token.setTokenHash(AccessTokens.hash(keys.access(now())));
        when(mapper.lock(5L)).thenReturn(connection);
        when(tokens.ofConnection(5L)).thenReturn(token);
        when(mapper.end(any(), any(), any())).thenReturn(1);
    }

    private static Date ago(Duration time) {
        return new Date(Connections.now().getTime() - time.toMillis());
    }

    private ConnectionKeys.Turn now() {
        return new ConnectionKeys.Turn(5, connection.getEpoch(), connection.getTurn(), connection.getTurnTime());
    }

    private String held(int turn, Duration age) {
        return keys.refresh(new ConnectionKeys.Turn(5, 0, turn, ago(age)));
    }

    private ConnectionEndEnum refused(String refresh, Connections.From from) {
        return assertThrows(OAuthException.class, () -> connections.refresh(refresh, "gforo-cli", from, SITE)).getReason();
    }

    @Test
    void theLatestGetsANewPairFromAnywhere() {
        String current = keys.refresh(now());
        Connections.Pair pair = connections.refresh(current, "gforo-cli", CAFE, SITE);
        assertEquals(5, connection.getTurn());
        assertNotEquals(current, pair.refresh());
        verify(tokens).turn(eq(5L), eq(AccessTokens.hash(pair.access())), any(), any(), notNull());
    }

    /** 一个 agent 开着两个窗口，各自记着各自的登录 */
    private void agent() {
        connection.setClientId(AGENT);
    }

    private Connections.Pair other(String refresh, Connections.From from) {
        return connections.refresh(refresh, AGENT, from, SITE);
    }

    @Test
    void aSecondWindowGetsAnHourOfItsOwnAndNothingToRefreshWith() {
        agent();
        Connections.Pair pair = other(held(1, Duration.ofHours(20)), HOME);
        assertNull(pair.refresh());
        assertNotEquals(keys.access(now()), pair.access());
        assertTrue(pair.seconds() <= 3600);
        assertEquals(4, connection.getTurn());
        verify(tokens).window(eq(5L), eq(AccessTokens.hash(pair.access())), any(), any());
        verify(tokens, never()).turn(any(), any(), any(), any(), any());
        verify(mapper, never()).turn(any());
        // 又开了一个，用的是同一个，前一个不会被挤掉
        token.setWindowTime(ago(Duration.ofMinutes(10)));
        token.setWindowHash(AccessTokens.hash(keys.window(5, 0, token.getWindowTime())));
        token.setWindowUntil(ago(Duration.ofMinutes(-50)));
        assertEquals(keys.window(5, 0, token.getWindowTime()), other(held(2, Duration.ofHours(9)), HOME).access());
        // 剩得不多了，换一个
        token.setWindowUntil(ago(Duration.ofMinutes(-5)));
        assertNotEquals(keys.window(5, 0, token.getWindowTime()), other(held(2, Duration.ofHours(9)), HOME).access());
        verify(tokens, times(2)).window(any(), any(), any(), any());
    }

    @Test
    void aWindowThatIsTooOldIsSentAwayButTheConnectionStays() {
        agent();
        OAuthException refused = assertThrows(OAuthException.class, () -> other(held(1, Duration.ofDays(8)), HOME));
        assertEquals("invalid_grant", refused.getError());
        assertNull(refused.getReason());
        verify(mapper, never()).end(any(), any(), any());
        verify(notifier, never()).reused(any(), any());
    }

    @Test
    void fromAnotherAddressOrProgramOrWithoutAnAddressItIsTheft() {
        agent();
        for (Connections.From from : new Connections.From[]{CAFE, Connections.From.of(HOME.ip(), "curl/8", true), Connections.From.of(HOME.ip(), "node", false)})
            assertEquals(ConnectionEndEnum.REUSED, assertThrows(OAuthException.class, () -> other(held(1, Duration.ofHours(20)), from)).getReason());
        verify(mapper, times(3)).end(eq(5L), eq(ConnectionEndEnum.REUSED), any());
        verify(notifier, times(3)).reused(any(), any());
    }

    /** 命令行的几个窗口用同一个文件，拿旧的来的不会是它自己 */
    @Test
    void theCommandLineHasNoSecondWindow() {
        assertEquals(ConnectionEndEnum.REUSED, refused(held(1, Duration.ofHours(20)), HOME));
        assertEquals(ConnectionEndEnum.REUSED, refused(held(3, Duration.ofHours(1)), HOME));
        verify(tokens, never()).window(any(), any(), any(), any());
    }

    @Test
    void aLostAnswerCanBeFetchedAgainLaterFromAnywhereAndWhatWasLostStops() {
        token.setUnused(true);
        String lost = keys.refresh(now());
        Connections.Pair pair = connections.refresh(held(3, Duration.ofHours(5)), "gforo-cli", CAFE, SITE);
        assertNotEquals(lost, pair.refresh());
        verify(tokens).turn(eq(5L), any(), any(), any(), isNull());
        // 又丢了一次，拿的还是同一个
        token.setTokenHash(AccessTokens.hash(pair.access()));
        connection.setTurnTime(ago(Duration.ofMinutes(20)));
        connections.refresh(held(3, Duration.ofHours(5)), "gforo-cli", Connections.From.of("192.0.2.1", "node", true), SITE);
        // 丢掉的那一对在别处冒出来
        connection.setTurnTime(ago(Duration.ofMinutes(20)));
        assertEquals(ConnectionEndEnum.REUSED, refused(lost, CAFE));
    }

    @Test
    void onceTheNewPairWasUsedTheOldOneFromElsewhereIsTheft() {
        assertEquals(ConnectionEndEnum.REUSED, refused(held(3, Duration.ofHours(5)), CAFE));
        verify(tokens).stop(eq(5L), any());
    }

    /** 同一台电脑上，回答丢了也给完整的一对，不当成另一个窗口 */
    @Test
    void aLostAnswerAtHomeGivesAWholePair() {
        agent();
        token.setUnused(true);
        assertNotNull(other(held(3, Duration.ofHours(5)), HOME).refresh());
        verify(tokens, never()).window(any(), any(), any(), any());
    }

    /** 两个人各拿着一个：后来的那个，就算在同一个地方、换过好几次以后，也认得出 */
    @Test
    void whoHoldsWhatWasCancelledIsAThiefEvenAtHomeAndMuchLater() {
        agent();
        token.setUnused(true);
        String cancelled = keys.refresh(now());
        Connections.Pair pair = other(held(3, Duration.ofHours(5)), HOME);
        assertEquals("4", connection.getTurnVoid());
        token.setUnused(false);
        for (int i = 0; i < 3; i++) {
            token.setTokenHash(AccessTokens.hash(pair.access()));
            connection.setTurnTime(new Date(connection.getTurnTime().getTime()));
            pair = other(pair.refresh(), HOME);
        }
        assertEquals(8, connection.getTurn());
        assertEquals(ConnectionEndEnum.REUSED, assertThrows(OAuthException.class, () -> other(cancelled, HOME)).getReason());
        verify(notifier).reused(any(), any());
    }

    /** 换来的那一对，用过 access_token 也算用过 */
    @Test
    void usingOnlyTheNewAccessTokenCountsAsUsed() {
        token.setUnused(false);
        assertEquals(ConnectionEndEnum.REUSED, refused(held(3, Duration.ofHours(5)), CAFE));
    }

    @Test
    void withinAMinuteARetryGetsTheSamePair() {
        connection.setTurnTime(ago(Duration.ofSeconds(30)));
        token.setTokenHash(AccessTokens.hash(keys.access(now())));
        assertEquals(keys.refresh(now()), connections.refresh(held(3, Duration.ofHours(1)), "gforo-cli", CAFE, SITE).refresh());
        assertEquals(ConnectionEndEnum.REUSED, refused(held(2, Duration.ofHours(2)), CAFE));
    }

    /** 存着的时间和算的时候差了一截（夏令时、换了密钥文件），不能给出去一对用不了的 */
    @Test
    void aPairThatDoesNotMatchWhatIsStoredIsReplaced() {
        token.setTokenHash("something else");
        connection.setTurnTime(ago(Duration.ofSeconds(30)));
        connections.refresh(held(3, Duration.ofHours(1)), "gforo-cli", HOME, SITE);
        assertEquals(5, connection.getTurn());
    }

    @Test
    void afterARestoredBackupPeopleStayConnected() {
        connections.refresh(held(9, Duration.ofMinutes(5)), "gforo-cli", CAFE, SITE);
        assertEquals(10, connection.getTurn());
    }

    @Test
    void theOwnerHasToConfirmAgainSometimes() {
        connection.setApproveTime(ago(Duration.ofDays(181)));
        assertEquals(ConnectionEndEnum.AGE, refused(keys.refresh(now()), HOME));
        connection.setApproveTime(ago(Duration.ofDays(31)));
        connection.setTurnTime(ago(Duration.ofDays(31)));
        assertEquals(ConnectionEndEnum.IDLE, refused(keys.refresh(now()), HOME));
        verify(notifier, never()).reused(any(), any());
    }

    @Test
    void anotherProgramOrAnEarlierRoundOrAnEndedConnectionGetsNothing() {
        assertEquals(ConnectionEndEnum.REVOKED, assertThrows(OAuthException.class, () -> connections.refresh(keys.refresh(now()), "gc_x", HOME, SITE)).getReason());
        String before = keys.refresh(now());
        connection.setEpoch(1);
        assertEquals(ConnectionEndEnum.REVOKED, refused(before, HOME));
        connection.setEpoch(0);
        connection.setEndTime(new Date());
        connection.setEndReason(ConnectionEndEnum.PASSWORD);
        assertEquals(ConnectionEndEnum.PASSWORD, refused(before, HOME));
        verify(mapper, never()).end(any(), any(), any());
    }

    @Test
    void theAccessTokenNeverOutlivesTheApproval() {
        connection.setApproveTime(new Date(ago(Duration.ofDays(180)).getTime() + 600_000));
        Connections.Pair pair = connections.refresh(keys.refresh(now()), "gforo-cli", HOME, SITE);
        assertTrue(pair.seconds() <= 600, () -> "" + pair.seconds());
    }

    @Test
    void onlyDisconnectingForgetsWhatWasRead() {
        connections.end(5L, ConnectionEndEnum.PASSWORD);
        verifyNoInteractions(bookmarks);
        connections.end(5L, ConnectionEndEnum.REVOKED);
        verify(bookmarks).forget("c:5");
    }

    @Test
    void remindersComeEarlyButNotAtOnce() {
        assertEquals(Duration.ofDays(7), new ConnectSettings.Periods(Duration.ofDays(30), Duration.ofDays(180)).notice());
        assertEquals(Duration.ofHours(6), new ConnectSettings.Periods(Duration.ofDays(1), Duration.ofDays(3)).notice());
    }
}
