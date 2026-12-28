package com.yugao.service.business.connect;

import com.yugao.domain.connect.AppConnection;
import com.yugao.domain.connect.ConnectRequest;
import com.yugao.domain.token.AccessToken;
import com.yugao.domain.user.User;
import com.yugao.enums.ConnectionEndEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.connect.ConnectClientMapper;
import com.yugao.mapper.connect.ConnectRequestMapper;
import com.yugao.mapper.connect.ConnectionMapper;
import com.yugao.mapper.token.AccessTokenMapper;
import com.yugao.service.business.open.Bookmarks;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.handler.UserHandler;
import com.yugao.vo.connect.ConnectionVO;
import com.yugao.vo.token.TokenVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 命令行和 agent 的连接：连上、刷新、到期、续上、断开。
 * 能不能做一件事仍然只看 access_token，这里不另外判断；这里管的是那个令牌什么时候换、什么时候停。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Connections {

    /** 每人最多连着这么多个，和自己动手建的令牌分开算 */
    public static final int MAX = 20;
    static final Duration ACCESS = Duration.ofHours(1);
    /** 刚换掉的 refresh_token，断网马上重试用，得到的是同一对。所有的程序都有 */
    static final Duration RETRY = Duration.ofSeconds(60);
    /** 刚换掉的 access_token，另一个窗口可能还在用 */
    static final Duration OLD_ACCESS = Duration.ofMinutes(5);
    /** 同一台电脑上别的窗口手里的旧 refresh_token，最多旧到这样 */
    static final Duration OTHER_WINDOW = Duration.ofDays(7);
    /** 几个窗口用的是同一个 access_token，剩的时间比这还短才换新的 */
    private static final Duration WORTH = Duration.ofMinutes(10);
    /** 断开以后还在列表里留多久 */
    private static final Duration KEPT = Duration.ofDays(30);
    private static final int SHOWN = 10;
    /** 作废的记着最近这么多次，更早的反正也太旧了 */
    private static final int VOIDS = 20;

    private final ConnectionMapper mapper;
    private final ConnectRequestMapper requests;
    private final ConnectClientMapper clients;
    private final AccessTokenMapper tokens;
    private final ConnectionKeys keys;
    private final ConnectSettings settings;
    private final ConnectNotifier notifier;
    private final UserHandler users;
    private final Bookmarks bookmarks;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transaction;

    /** 从哪里、哪个程序来的。reported 是网站的服务器有没有说访客的地址，没说的话所有人看起来都在同一个地方，不能拿来认人。 */
    public record From(String ip, String agent, boolean reported) {

        public static From of(String ip, String userAgent, boolean reported) {
            String agent = userAgent == null ? "" : userAgent.strip().split("[/ ]", 2)[0].toLowerCase(Locale.ROOT);
            return new From(ip, agent.length() > 60 ? agent.substring(0, 60) : agent, reported);
        }

        boolean sameAs(AppConnection connection) {
            return reported && ip != null && !ip.equals("unknown") && ip.equals(connection.getTurnIp()) && agent.equals(connection.getTurnAgent());
        }
    }

    /** 交给程序的一对令牌。refresh 是空的：只让它再用一小时，它手里原来的那个留着用。 */
    public record Pair(Long connection, String access, long seconds, String refresh, List<TokenScopeEnum> scopes, Date approveBy) {

        @Override
        public String toString() {
            return "Pair[" + connection + "]";
        }
    }

    record Due(Date at, ConnectionEndEnum why) {}

    /** 数据库里只记到秒。 */
    static Date now() {
        return Date.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    private static Date plus(Date from, Duration more) {
        return new Date(from.getTime() + more.toMillis());
    }

    /** 什么时候要本人再点一次，是哪一种。 */
    static Due due(AppConnection connection, ConnectSettings.Periods periods) {
        Date last = Stream.of(connection.getApproveTime(), connection.getTurnTime(), connection.getUsedTime()).filter(Objects::nonNull).max(Date::compareTo).orElseThrow();
        Date idle = plus(last, periods.idle()), age = plus(connection.getApproveTime(), periods.age());
        return idle.before(age) ? new Due(idle, ConnectionEndEnum.IDLE) : new Due(age, ConnectionEndEnum.AGE);
    }

    // —— 连上

    /** 新连上的，news 是要告诉本人有了新的连接。 */
    record Made(Pair pair, AppConnection connection, boolean news) {}

    /** 本人点过“连上”以后，程序来领。要在事务里用。 */
    Made connect(ConnectRequest request, String program, From from) {
        Date now = now();
        Long me = request.getUserId();
        // 同一个人的排着队来，数出来的才准
        tokens.queue(me);
        User user = users.getUser(me);
        if (user == null || user.getStatus() != StatusEnum.NORMAL)
            throw new OAuthException("access_denied", "This account cannot be used at the moment", ConnectionEndEnum.DISABLED);
        AppConnection connection = known(request);
        boolean fresh = connection == null, news = fresh || !connection.getClientId().equals(request.getClientId());
        if ((fresh || !connection.live()) && mapper.live(me) >= MAX)
            throw new OAuthException("access_denied", "This member already has " + MAX + " connections. They need to disconnect one on the website first");
        if (fresh) {
            connection = new AppConnection();
            connection.setUserId(me);
            connection.setDeviceHash(request.getDeviceHash());
            connection.setName(request.getName());
            connection.setCreateTime(now);
            connection.setEpoch(0);
            connection.setTurn(0);
        } else if (!connection.live() && !connection.getEndReason().renewable()) {
            // 真的断开过，以前发出去的全都不再算数
            connection.setEpoch(connection.getEpoch() + 1);
            connection.setTurn(0);
            connection.setTurnVoid(null);
        } else {
            // 一直连着，或者只是到期了：另一个窗口手里的还能接着用
            connection.setTurn(connection.getTurn() + 1);
        }
        connection.setTurnBase(connection.getTurn());
        connection.setClientId(request.getClientId());
        connection.setPlace(request.getRedirectUri() == null ? null : ReturnAddress.place(request.getRedirectUri()));
        connection.setApproveTime(now);
        connection.setApproveIp(request.getIp());
        connection.setTurnTime(now);
        connection.setTurnIp(from.ip());
        connection.setTurnAgent(from.agent());
        if (fresh)
            mapper.insert(connection);
        else
            mapper.again(connection);
        connection.setEndTime(null);
        connection.setEndReason(null);
        AccessToken token = fresh ? null : tokens.ofConnection(connection.getId());
        if (token == null) {
            token = new AccessToken();
            token.setUserId(me);
            token.setConnectionId(connection.getId());
            token.setCreateTime(now);
        }
        String access = keys.access(turnOf(connection));
        token.setName(program);
        token.setTokenHash(AccessTokens.hash(access));
        token.setHint(access.substring(access.length() - 4));
        token.setScopes(request.getScopes());
        token.setExpireTime(expiry(now, due(connection, settings.periods())));
        token.setUnused(true);
        if (token.getId() == null)
            tokens.insert(token);
        else
            tokens.updateById(token);
        requests.became(request.getId(), connection.getId());
        return new Made(pair(connection, token, now), connection, news);
    }

    /** 事务提交以后再说，没连成的不会先收到通知。 */
    void tell(Made made) {
        if (made.news())
            notifier.connected(made.connection(), made.connection().getApproveIp());
    }

    /** 本人选了接着用哪一条，或者同一台电脑又来了。 */
    private AppConnection known(ConnectRequest request) {
        Long id = request.getConnectionId() != null ? request.getConnectionId()
                : request.getDeviceHash() == null ? null : mapper.sameDevice(request.getUserId(), request.getClientId(), request.getDeviceHash());
        AppConnection found = id == null ? null : mapper.lock(id);
        return found != null && found.getUserId().equals(request.getUserId()) ? found : null;
    }

    private static ConnectionKeys.Turn turnOf(AppConnection connection) {
        return new ConnectionKeys.Turn(connection.getId(), connection.getEpoch(), connection.getTurn(), connection.getTurnTime());
    }

    private static Date expiry(Date now, Due due) {
        Date usual = plus(now, ACCESS);
        return due.at().before(usual) ? due.at() : usual;
    }

    private Pair pair(AppConnection connection, AccessToken token, Date now) {
        ConnectionKeys.Turn turn = turnOf(connection);
        return pair(connection, token, keys.access(turn), token.getExpireTime(), keys.refresh(turn), now);
    }

    private Pair pair(AppConnection connection, AccessToken token, String access, Date until, String refresh, Date now) {
        return new Pair(connection.getId(), access, Math.max(1, (until.getTime() - now.getTime()) / 1000), refresh, TokenScopeEnum.parse(token.getScopes()), due(connection, settings.periods()).at());
    }

    // —— 刷新

    private record Outcome(Pair pair, ConnectionEndEnum why, AppConnection stolen) {

        static Outcome of(ConnectionEndEnum why) {
            return new Outcome(null, why, null);
        }

        static Outcome of(Pair pair) {
            return new Outcome(pair, null, null);
        }
    }

    /**
     * 用 refresh_token 换一对新的。不是最新的那个来了，按下面的顺序看，都不是就当作被人偷了，整条断开并告诉本人：
     * 1. 刚换掉不到一分钟：断网重试，给同一对；
     * 2. 上次拿它换来的那一对从来没人用过：回答丢在路上了（合上盖子、断网），换一对新的，丢掉的那一对作废。以后有人拿丢掉的那一对来，就是有两个人在用，算被偷了；
     * 3. 和上次刷新是同一个地址、同一个程序：多半是同一台电脑上的另一个窗口，它不知道已经换过了。
     *    可是一个办公室、一个 VPN 里的人地址都一样，程序的名字也能随便报，所以只让它再用一小时，不给现在这一对；太旧的不给，也不断开。
     *    我们自己的命令行不算：它的几个窗口用同一个文件，轮流刷新，不会拿旧的来。
     */
    public Pair refresh(String refresh, String client, From from, String site) {
        ConnectionKeys.Turn shown = keys.read(refresh);
        if (shown == null)
            throw ended(ConnectionEndEnum.REVOKED, site);
        Outcome outcome = transaction.execute(status -> turn(shown, client, from));
        if (outcome.stolen() != null) {
            hangUp(outcome.stolen().getId());
            notifier.reused(outcome.stolen(), from.ip());
        }
        if (outcome.pair() != null)
            return outcome.pair();
        if (outcome.why() == null)
            throw new OAuthException("invalid_grant", "This window has been open for too long with an old sign-in. Sign in again here; the owner confirms it on the website. Other windows keep working. All connections: " + site + "/connect");
        throw ended(outcome.why(), site);
    }

    private Outcome turn(ConnectionKeys.Turn shown, String client, From from) {
        Date now = now();
        AppConnection connection = mapper.lock(shown.connection());
        if (connection == null || !connection.getClientId().equals(client) || shown.epoch() != connection.getEpoch())
            return Outcome.of(ConnectionEndEnum.REVOKED);
        if (!connection.live())
            return Outcome.of(connection.getEndReason());
        User user = users.getUser(connection.getUserId());
        if (user == null || user.getStatus() != StatusEnum.NORMAL)
            return Outcome.of(ConnectionEndEnum.DISABLED);
        AccessToken token = tokens.ofConnection(connection.getId());
        connection.setUsedTime(token.getLastUsedTime());
        Due due = due(connection, settings.periods());
        if (!due.at().after(now)) {
            stop(connection.getId(), due.why(), now);
            return Outcome.of(due.why());
        }
        // 比记着的还新，是数据库从备份里恢复过。确实是我们发的，接着用
        boolean lost = false;
        if (shown.turn() < connection.getTurn()) {
            boolean last = shown.turn() == connection.getTurnBase();
            boolean retry = last && now.getTime() - connection.getTurnTime().getTime() <= RETRY.toMillis();
            // 算出来的要和存着的对得上才给。夏令时往回拨、换过密钥文件时会对不上，那就当成要换新的
            if (retry && AccessTokens.hash(keys.access(turnOf(connection))).equals(token.getTokenHash()))
                return Outcome.of(pair(connection, token, now));
            lost = !retry && last && Boolean.TRUE.equals(token.getUnused());
            if (!retry && !lost) {
                if (voids(connection).contains(shown.turn()) || ConnectClients.CLI.equals(client) || !from.sameAs(connection)) {
                    stop(connection.getId(), ConnectionEndEnum.REUSED, now);
                    return new Outcome(null, ConnectionEndEnum.REUSED, connection);
                }
                return now.getTime() - shown.at().getTime() > OTHER_WINDOW.toMillis() ? new Outcome(null, null, null) : Outcome.of(window(connection, token, now));
            }
        }
        if (lost)
            cancel(connection);
        // 回答丢了的，再丢一次也还是拿同一个来换，所以记的一直是它
        connection.setTurnBase(lost ? shown.turn() : Math.max(shown.turn(), connection.getTurn()));
        connection.setTurn(Math.max(shown.turn(), connection.getTurn()) + 1);
        connection.setTurnTime(now);
        connection.setTurnIp(from.ip());
        connection.setTurnAgent(from.agent());
        String access = keys.access(turnOf(connection));
        token.setExpireTime(expiry(now, due(connection, settings.periods())));
        mapper.turn(connection);
        tokens.turn(connection.getId(), AccessTokens.hash(access), access.substring(access.length() - 4), token.getExpireTime(), lost ? null : plus(now, OLD_ACCESS));
        return Outcome.of(pair(connection, token, now));
    }

    /** 现在这一对没人用过，作废。后来又有人拿着它来，就是有两个人在用，在同一个地方也不行。 */
    private static void cancel(AppConnection connection) {
        List<Integer> gone = Stream.concat(voids(connection).stream(), Stream.of(connection.getTurn())).toList();
        connection.setTurnVoid(gone.stream().skip(Math.max(0, gone.size() - VOIDS)).map(String::valueOf).collect(Collectors.joining(",")));
    }

    private static List<Integer> voids(AppConnection connection) {
        return connection.getTurnVoid() == null ? List.of() : Stream.of(connection.getTurnVoid().split(",")).map(Integer::valueOf).toList();
    }

    /** 给另外开着的窗口的。那么多个窗口用同一个，不会互相挤掉，也不碰现在这一对。 */
    private Pair window(AppConnection connection, AccessToken token, Date now) {
        Date from = token.getWindowTime(), until = token.getWindowUntil();
        String access = from == null ? null : keys.window(connection.getId(), connection.getEpoch(), from);
        if (access == null || until == null || until.getTime() - now.getTime() < WORTH.toMillis() || !AccessTokens.hash(access).equals(token.getWindowHash())) {
            access = keys.window(connection.getId(), connection.getEpoch(), now);
            until = expiry(now, due(connection, settings.periods()));
            tokens.window(connection.getId(), AccessTokens.hash(access), now, until);
        }
        return pair(connection, token, access, until, null, now);
    }

    private boolean stop(Long id, ConnectionEndEnum why, Date now) {
        return mapper.end(id, why, now) == 1 && tokens.stop(id, now) >= 0;
    }

    /** 说清楚接下来谁要做什么，agent 会把这句话转告给人。 */
    private static OAuthException ended(ConnectionEndEnum why, String site) {
        String text = switch (why) {
            case IDLE -> "This connection has not been used for a long time. Its owner needs to open " + site + "/connect and confirm it with one click, then it works again";
            case AGE -> "It is time to confirm this connection again. Its owner needs to open " + site + "/connect and confirm it with one click, then it works again";
            case REVOKED -> "This connection was ended. Connect again; the owner confirms it on the website. All connections: " + site + "/connect";
            case REUSED -> "This connection was ended for safety, because an old sign-in was used from somewhere else. Connect again; the owner confirms it on the website. Details: " + site + "/connect";
            case PASSWORD -> "The owner changed their password, which ends all connections. Connect again; the owner confirms it on the website. All connections: " + site + "/connect";
            case DISABLED -> "This account cannot be used at the moment";
        };
        return new OAuthException("invalid_grant", text, why);
    }

    // —— 断开

    /** 程序自己退出。认不认得都一样，不说出去。 */
    public void revoke(String token, String client) {
        ConnectionKeys.Turn shown = keys.read(token);
        AppConnection connection = null;
        if (shown != null) {
            connection = mapper.selectById(shown.connection());
            if (connection != null && connection.getEpoch() != shown.epoch())
                return;
        } else if (token != null) {
            AccessToken found = tokens.byHash(AccessTokens.hash(token));
            if (found != null && found.getConnectionId() != null)
                connection = mapper.selectById(found.getConnectionId());
        }
        if (connection != null && (client == null || client.equals(connection.getClientId())))
            end(connection.getId(), ConnectionEndEnum.REVOKED);
    }

    /** 本人在网页上点了“断开”。 */
    public void disconnect(Long me, Long id) {
        mine(me, id);
        end(id, ConnectionEndEnum.REVOKED);
    }

    /** 改密码、停用账号：全部断开，点了“连上”还没领走的也作废。 */
    public void endAll(Long me, ConnectionEndEnum why) {
        // 先拦住正要连上的，再断开已经连上的，中间不会漏掉一个
        requests.drop(me);
        for (Long id : mapper.open(me))
            end(id, why);
    }

    void end(Long id, ConnectionEndEnum why) {
        if (!Boolean.TRUE.equals(transaction.execute(status -> stop(id, why, now()))))
            return;
        hangUp(id);
        // 本人不要了，下次再连就从头看起；改密码这些不是不要了，书签留着
        if (why == ConnectionEndEnum.REVOKED)
            bookmarks.forget(Bookmarks.OF_CONNECTION + id);
    }

    /** 开着的实时连接也断掉。 */
    private void hangUp(Long id) {
        AccessToken token = tokens.ofConnection(id);
        if (token != null)
            AccessTokens.disconnect(redis, "t" + token.getId());
    }

    private AppConnection mine(Long me, Long id) {
        AppConnection connection = mapper.withUse(id);
        if (connection == null || !connection.getUserId().equals(me))
            throw new BusinessException(ResultCodeEnum.CONNECTION_NOT_FOUND);
        return connection;
    }

    // —— 本人在网页上看和改

    /** 还连着，或者到期了，点一下接着用。那边的程序什么都不用重新弄。 */
    public ConnectionVO renew(Long me, Long id, String ip) {
        transaction.executeWithoutResult(status -> {
            tokens.queue(me);
            AppConnection connection = mine(me, id);
            if (!connection.live() && mapper.live(me) >= MAX)
                throw new BusinessException(ResultCodeEnum.CONNECT_LIMIT);
            if (mapper.renew(id, ip, now()) == 0)
                throw new BusinessException(ResultCodeEnum.CONNECTION_ENDED);
        });
        return show(mine(me, id));
    }

    /** 改能做的事，马上生效。只有本人登录了能改，拿着令牌的走不到这里。 */
    public ConnectionVO allow(Long me, Long id, Set<TokenScopeEnum> scopes) {
        if (!mine(me, id).live())
            throw new BusinessException(ResultCodeEnum.CONNECTION_ENDED);
        tokens.scopes(id, TokenScopeEnum.join(scopes));
        return show(mine(me, id));
    }

    public List<ConnectionVO> of(Long me) {
        return show(mapper.of(me));
    }

    private ConnectionVO show(AppConnection connection) {
        return show(List.of(connection)).get(0);
    }

    private List<ConnectionVO> show(List<AppConnection> connections) {
        if (connections.isEmpty())
            return List.of();
        Map<Long, AccessToken> held = tokens.ofConnections(connections.stream().map(AppConnection::getId).toList()).stream().collect(Collectors.toMap(AccessToken::getConnectionId, token -> token));
        Map<Long, List<TokenVO.Did>> did = held.isEmpty() ? Map.of() : tokens.logs(held.values().stream().map(AccessToken::getId).toList(), SHOWN).stream()
                .collect(Collectors.groupingBy(AccessTokenMapper.Log::tokenId, Collectors.mapping(log -> new TokenVO.Did(log.action(), log.targetId(), log.detail(), log.createTime()), Collectors.toList())));
        ConnectSettings.Periods periods = settings.periods();
        Date now = new Date();
        return connections.stream().filter(connection -> held.containsKey(connection.getId())).map(connection -> {
            AccessToken token = held.get(connection.getId());
            // 到期了，定时任务还没走到的，也按到期的显示
            Due due = due(connection, periods);
            boolean over = connection.live() && !due.at().after(now), live = connection.live() && !over;
            ConnectionEndEnum why = over ? due.why() : connection.getEndReason();
            return new ConnectionVO(connection.getId(), connection.getClientId().equals(ConnectClients.CLI), connection.getName(), token.getName(), connection.getPlace(),
                    TokenScopeEnum.parse(token.getScopes()), connection.getCreateTime(), connection.getApproveTime(), live ? due.at() : null,
                    token.getLastUsedTime(), token.getLastUsedIp(), live ? token.getWindowTime() : null, over ? due.at() : connection.getEndTime(), why, live || why.renewable(), did.getOrDefault(token.getId(), List.of()));
        }).toList();
    }

    // —— 定期

    /** 到期的停掉。站长把时间改短以后也马上来一次。 */
    @Scheduled(initialDelayString = "PT40S", fixedDelayString = "PT5M")
    public void lapse() {
        each(Duration.ZERO, (connection, due, now) -> {
            if (due.at().after(now) || !Boolean.TRUE.equals(transaction.execute(status ->
                    mapper.lapse(connection.getId(), due.why(), connection.getApproveTime(), now) == 1 && tokens.stop(connection.getId(), now) >= 0)))
                return;
            hangUp(connection.getId());
            if (connection.getWarnedFor() == null)
                notifier.lapsed(connection);
        });
    }

    /** 快到期的提醒一次。之后又用过、到期时间往后挪了很多的，快到时再提醒。 */
    @Scheduled(initialDelayString = "PT70S", fixedDelayString = "PT30M")
    public void warn() {
        Duration ahead = settings.periods().notice();
        each(ahead, (connection, due, now) -> {
            Date before = connection.getWarnedFor();
            if (!due.at().after(now) || before != null && Math.abs(due.at().getTime() - before.getTime()) < ahead.toMillis())
                return;
            if (mapper.warned(connection.getId(), due.at(), before) == 1)
                notifier.soon(connection, due.at());
        });
    }

    private interface Each {
        void at(AppConnection connection, Due due, Date now);
    }

    private void each(Duration ahead, Each action) {
        ConnectSettings.Periods periods = settings.periods();
        Date now = now();
        Date idle = plus(now, ahead.minus(periods.idle())), age = plus(now, ahead.minus(periods.age()));
        Long after = 0L;
        for (List<AppConnection> found = mapper.due(idle, age, after); !found.isEmpty(); found = mapper.due(idle, age, after))
            for (AppConnection connection : found) {
                after = connection.getId();
                try {
                    action.at(connection, due(connection, periods), now);
                } catch (RuntimeException e) {
                    log.error("连接 {} 的到期没处理好", connection.getId(), e);
                }
            }
    }

    @Scheduled(initialDelayString = "PT3M", fixedDelayString = "PT1H")
    public void clean() {
        Date now = now(), before = plus(now, KEPT.negated());
        requests.clean(plus(now, Duration.ofDays(-1)));
        for (Long id : mapper.old(before)) {
            AccessToken token = tokens.ofConnection(id);
            if (mapper.remove(id, before) == 1 && token != null) {
                tokens.deleteById(token.getId());
                tokens.forget(token.getId());
                bookmarks.forget(Bookmarks.OF_CONNECTION + id);
            }
        }
        clients.clean(before);
    }
}
