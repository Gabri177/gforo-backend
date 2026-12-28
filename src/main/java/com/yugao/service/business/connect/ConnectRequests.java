package com.yugao.service.business.connect;

import com.yugao.domain.connect.AppConnection;
import com.yugao.domain.connect.ConnectRequest;
import com.yugao.dto.connect.ApproveDTO;
import com.yugao.enums.ConnectRequestEnum;
import com.yugao.enums.ConnectionEndEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.connect.ConnectRequestMapper;
import com.yugao.mapper.connect.ConnectionMapper;
import com.yugao.mapper.token.AccessTokenMapper;
import com.yugao.domain.token.AccessToken;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.vo.connect.AskVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 从“想连上”到“连上了”。命令行走设备授权（RFC 8628），agent 走授权码加 PKCE（OAuth 2.1），中间都停在同一个网页上，等本人点一下。
 * 点之前什么都没有发生；点之后也只有当初来问的那个程序领得走。
 */
@Service
@RequiredArgsConstructor
public class ConnectRequests {

    static final Duration WAIT = Duration.ofMinutes(10);
    /** agent 的 code 是浏览器马上带回去的，不用留很久 */
    static final Duration CODE = Duration.ofMinutes(2);
    private static final int INTERVAL = 3;
    private static final int MAX_STATE = 1000, MAX_DEVICE_ID = 200;
    /** agent 默认能做的，私信和上传要本人自己打开 */
    private static final Set<TokenScopeEnum> USUAL = EnumSet.of(TokenScopeEnum.READ, TokenScopeEnum.POST, TokenScopeEnum.REACT, TokenScopeEnum.NOTIFY);
    /** 放了一天没用的，多半就是想接着用它 */
    private static final Duration IDLE = Duration.ofDays(1);

    private final ConnectRequestMapper mapper;
    private final ConnectionMapper connections;
    private final AccessTokenMapper tokens;
    private final ConnectClients clients;
    private final Connections maker;
    private final TransactionTemplate transaction;

    public record Device(String deviceCode, String userCode, long seconds, int interval) {

        @Override
        public String toString() {
            return "Device[]";
        }
    }

    /** 去网页上问本人（ask），或者带着错误回到程序那里（to）。两个都没有时，problem 是要在网页上说的。 */
    public record Start(String ask, String to, String problem) {}

    // —— 程序来问

    public Device device(Map<String, String> form, String ip) {
        if (!ConnectClients.CLI.equals(form.get("client_id")))
            throw new OAuthException("unauthorized_client", "Only the gforo command-line tool signs in this way. Other programs use the address in /.well-known/oauth-authorization-server");
        String device = form.get("device_id");
        if (device != null && device.length() > MAX_DEVICE_ID)
            throw new OAuthException("invalid_request", "device_id is too long");
        String name = ProgramName.clean(form.get("device_name"), ProgramName.DEVICE), secret = Secrets.random(), code = Secrets.userCode();
        ConnectRequest request = request(code, ConnectClients.CLI, name.isEmpty() || ProgramName.pretends(name) ? ProgramName.CLI : name, form.get("scope"), ip);
        request.setUserCode(code);
        request.setSecretHash(AccessTokens.hash(secret));
        request.setDeviceHash(device == null || device.isBlank() ? null : AccessTokens.hash(device.strip()));
        mapper.insert(request);
        return new Device(secret, code.substring(0, 4) + "-" + code.substring(4), WAIT.toSeconds(), INTERVAL);
    }

    private static ConnectRequest request(String ask, String client, String name, String scope, String ip) {
        ConnectRequest request = new ConnectRequest();
        request.setAskHash(AccessTokens.hash(ask));
        request.setClientId(client);
        request.setName(name);
        request.setScopes(TokenScopeEnum.join(wanted(scope)));
        request.setIp(ip);
        request.setStatus(ConnectRequestEnum.WAITING);
        request.setPollSeconds(INTERVAL);
        request.setCreateTime(Connections.now());
        request.setExpireTime(new Date(request.getCreateTime().getTime() + WAIT.toMillis()));
        return request;
    }

    /** 不认识的不管，标准里允许。 */
    static Set<TokenScopeEnum> wanted(String scope) {
        Set<String> asked = scope == null ? Set.of() : new HashSet<>(Arrays.asList(scope.strip().split("\\s+")));
        return Arrays.stream(TokenScopeEnum.values()).filter(known -> asked.contains(known.code())).collect(Collectors.toCollection(() -> EnumSet.noneOf(TokenScopeEnum.class)));
    }

    /** 浏览器被 agent 带到 /oauth/authorize。不认识的程序、没登记过的地址，绝不跳过去。 */
    public Start authorize(Map<String, String> query, String site, String ip) {
        String id = query.get("client_id"), back = query.get("redirect_uri"), state = query.get("state");
        ConnectClients.Client client;
        try {
            client = clients.find(id);
        } catch (ClientPages.Busy e) {
            return new Start(null, null, "busy");
        }
        if (client == null)
            return new Start(null, null, "client");
        if (back == null && client.redirects().size() == 1)
            back = client.redirects().get(0);
        if (!client.returnsTo(back))
            return new Start(null, null, "address");
        if (state != null && state.length() > MAX_STATE)
            return wrong(back, null, site, "invalid_request", "state is too long");
        if (!"code".equals(query.get("response_type")))
            return wrong(back, state, site, "unsupported_response_type", "Use response_type=code");
        String challenge = query.get("code_challenge");
        if (challenge == null || !challenge.matches("[A-Za-z0-9_-]{43}") || !"S256".equals(query.get("code_challenge_method")))
            return wrong(back, state, site, "invalid_request", "Send code_challenge with code_challenge_method=S256");
        if (!ours(query.get("resource"), site))
            return wrong(back, state, site, "invalid_target", "resource must be " + site + "/mcp");
        String ask = Secrets.random();
        ConnectRequest request = request(ask, client.id(), client.name(), query.get("scope"), ip);
        request.setRedirectUri(back);
        request.setState(state);
        request.setChallenge(challenge);
        mapper.insert(request);
        clients.used(client.id());
        return new Start(ask, null, null);
    }

    /** 回到这台电脑的才自动带着错误回去；别的网站谁都能登记，停在我们的网页上说。 */
    private static Start wrong(String back, String state, String site, String error, String description) {
        return ReturnAddress.local(back) ? new Start(null, back(back, "error", error, "error_description", description, "state", state, "iss", site), null) : new Start(null, null, "request");
    }

    /** 令牌是给哪里用的，只能是我们自己。 */
    static boolean ours(String resource, String site) {
        return resource == null || resource.isEmpty() || List.of(site, site + "/", site + "/mcp", site + "/open/v1").contains(resource);
    }

    private static String back(String to, String... pairs) {
        StringBuilder out = new StringBuilder(to);
        char next = to.indexOf('?') < 0 ? '?' : '&';
        for (int i = 0; i < pairs.length; i += 2)
            if (pairs[i + 1] != null) {
                out.append(next).append(pairs[i]).append('=').append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8).replace("+", "%20"));
                next = '&';
            }
        return out.toString();
    }

    // —— 网页上

    /** 网址里带着的那一串，或者人自己输的码（大小写、横线、空格都不计较）。 */
    private ConnectRequest found(String ask) {
        String text = ask == null ? "" : ask.strip(), code = text.replaceAll("[\\s-]", "").toUpperCase();
        ConnectRequest request = text.isEmpty() ? null : mapper.byAsk(AccessTokens.hash(code.matches("[A-Z]{8}") ? code : text));
        if (request == null)
            throw new BusinessException(ResultCodeEnum.CONNECT_ASK_GONE);
        return request;
    }

    /** @param me 没登录是 null，那就只说是命令行还是 agent */
    public AskVO view(String ask, Long me, String ip) {
        ConnectRequest request = found(ask);
        boolean cli = request.getUserCode() != null;
        ConnectRequestEnum status = request.getStatus();
        if (status == ConnectRequestEnum.WAITING && request.expired(new Date()))
            throw new BusinessException(ResultCodeEnum.CONNECT_ASK_GONE);
        String site = ClientPages.isAddress(request.getClientId()) ? java.net.URI.create(request.getClientId()).getHost() : null;
        if (me == null)
            return new AskVO(cli, status, request.getExpireTime(), cli ? null : request.getName(), null, site, null, null, null, null, null, null, null, null, null, null);
        List<TokenScopeEnum> wanted = TokenScopeEnum.parse(request.getScopes());
        List<AppConnection> alike = alike(request, me);
        Map<Long, AccessToken> held = alike.isEmpty() ? Map.of() : tokens.ofConnections(alike.stream().map(AppConnection::getId).toList()).stream().collect(Collectors.toMap(AccessToken::getConnectionId, Function.identity()));
        List<AskVO.Old> old = alike.stream().filter(one -> held.containsKey(one.getId())).map(one -> {
            AccessToken token = held.get(one.getId());
            return new AskVO.Old(one.getId(), one.getName(), TokenScopeEnum.parse(token.getScopes()), one.getCreateTime(), token.getLastUsedTime(), !one.live());
        }).toList();
        Long continued = old.isEmpty() || !continues(request, alike.get(0), held.get(alike.get(0).getId())) ? null : old.get(0).id();
        // 接着用原来的，能做的事也照旧；它这次想多要的单独说出来
        Set<TokenScopeEnum> chosen = continued != null ? EnumSet.copyOf(old.get(0).scopes()) : cli ? (wanted.isEmpty() ? EnumSet.allOf(TokenScopeEnum.class) : EnumSet.copyOf(wanted)) : EnumSet.copyOf(USUAL);
        if (continued == null && !cli && wanted.contains(TokenScopeEnum.UPLOAD))
            chosen.add(TokenScopeEnum.UPLOAD);
        boolean near = Objects.equals(request.getIp(), ip);
        // 命令行不在他身边的，多半是别人发来的链接。私信要他自己打开
        if (cli && continued == null && !near)
            chosen.remove(TokenScopeEnum.MESSAGE);
        List<TokenScopeEnum> extra = continued == null ? List.of() : wanted.stream().filter(scope -> !chosen.contains(scope)).toList();
        // 原来没给看私信的，不能再来问一次就悄悄带上
        extra.stream().filter(scope -> scope != TokenScopeEnum.MESSAGE).forEach(chosen::add);
        String code = cli ? request.getUserCode().substring(0, 4) + "-" + request.getUserCode().substring(4) : null;
        return new AskVO(cli, status, request.getExpireTime(), request.getName(), code, site, cli ? null : ReturnAddress.place(request.getRedirectUri()), !cli && ReturnAddress.local(request.getRedirectUri()),
                request.getIp(), near, request.getCreateTime(), wanted, List.copyOf(chosen), extra, old, continued);
    }

    /** 可能是同一个的，最像的在前：同一台电脑、同一个编号，或者名字和要回去的地方都一样（重新登记过的，名字能冒充，所以只给人选）。 */
    private List<AppConnection> alike(ConnectRequest request, Long me) {
        String place = request.getRedirectUri() == null ? null : ReturnAddress.place(request.getRedirectUri());
        return connections.of(me).stream().filter(one -> request.getUserCode() != null ? sameDevice(request, one)
                        : one.getClientId().equals(request.getClientId()) || one.getDeviceHash() == null && one.getName().equals(request.getName()) && Objects.equals(one.getPlace(), place))
                .sorted(Comparator.comparing((AppConnection one) -> !one.getClientId().equals(request.getClientId())).thenComparing(AppConnection::live).thenComparing(AppConnection::getId, Comparator.reverseOrder()))
                .limit(5).toList();
    }

    private static boolean sameDevice(ConnectRequest request, AppConnection one) {
        return request.getDeviceHash() != null && one.getClientId().equals(request.getClientId()) && request.getDeviceHash().equals(one.getDeviceHash());
    }

    /** 默认接着用哪一条。网址当编号的程序，几台电脑用的是同一个编号，所以还在用着的那条先当成别的电脑。 */
    private static boolean continues(ConnectRequest request, AppConnection one, AccessToken token) {
        if (!one.getClientId().equals(request.getClientId()))
            return false;
        if (!ClientPages.isAddress(one.getClientId()) || !one.live())
            return true;
        Date used = token == null || token.getLastUsedTime() == null ? one.getApproveTime() : token.getLastUsedTime();
        return System.currentTimeMillis() - used.getTime() > IDLE.toMillis();
    }

    /** 本人点了“连上”。返回要让浏览器回到哪里，命令行的不用回，是 null。 */
    public String approve(Long me, ApproveDTO dto, String site) {
        ConnectRequest request = found(dto.ask());
        boolean cli = request.getUserCode() != null;
        Long chosen = cli ? null : dto.connection();
        if (cli && request.getDeviceHash() != null)
            chosen = connections.sameDevice(me, request.getClientId(), request.getDeviceHash());
        AppConnection continued = null;
        if (chosen != null) {
            Long id = chosen;
            // 只能选页面上给出来的那几条
            continued = alike(request, me).stream().filter(one -> one.getId().equals(id)).findFirst().orElseThrow(() -> new BusinessException(ResultCodeEnum.CONNECTION_NOT_FOUND));
        }
        if ((continued == null || !continued.live()) && connections.live(me) >= Connections.MAX)
            throw new BusinessException(ResultCodeEnum.CONNECT_LIMIT);
        Date now = Connections.now();
        String code = cli ? null : Secrets.random();
        Date until = cli ? new Date(Math.max(request.getExpireTime().getTime(), now.getTime() + CODE.toMillis())) : new Date(now.getTime() + CODE.toMillis());
        if (mapper.approve(request.getId(), me, TokenScopeEnum.join(dto.scopes()), chosen, code == null ? null : AccessTokens.hash(code), until, now) == 0)
            throw new BusinessException(request.expired(now) ? ResultCodeEnum.CONNECT_ASK_GONE : ResultCodeEnum.CONNECT_ASK_DONE);
        return cli ? null : back(request.getRedirectUri(), "code", code, "state", request.getState(), "iss", site);
    }

    /** 不是我。命令行那边会收到“不同意”；agent 那边不回去，免得被带到别人的网站。 */
    public void deny(Long me, String ask) {
        ConnectRequest request = found(ask);
        if (mapper.deny(request.getId(), me, Connections.now()) == 0 && request.getStatus() != ConnectRequestEnum.DENIED)
            throw new BusinessException(request.expired(new Date()) ? ResultCodeEnum.CONNECT_ASK_GONE : ResultCodeEnum.CONNECT_ASK_DONE);
    }

    // —— 程序来领

    /** 命令行隔几秒来问一次，点了没有。 */
    public Connections.Pair poll(String deviceCode, String client, Connections.From from) {
        ConnectRequest request = deviceCode == null ? null : mapper.bySecret(AccessTokens.hash(deviceCode));
        if (request == null || request.getUserCode() == null || !request.getClientId().equals(client))
            throw new OAuthException("invalid_grant", "This device_code is unknown. Start again");
        Date now = new Date();
        if (request.getStatus() == ConnectRequestEnum.DENIED)
            throw new OAuthException("access_denied", "The owner said no on the website");
        if (request.getStatus() == ConnectRequestEnum.USED)
            throw new OAuthException("invalid_grant", "This device_code was already used. Start again");
        if (request.expired(now))
            throw new OAuthException("expired_token", "Nobody confirmed it in time. Start again");
        if (mapper.poll(request.getId(), now) == 0) {
            mapper.slowDown(request.getId(), now);
            throw new OAuthException("slow_down", "Wait longer between two tries");
        }
        if (request.getStatus() == ConnectRequestEnum.WAITING)
            throw new OAuthException("authorization_pending", "Waiting for the owner to confirm it on the website");
        return take(request, ProgramName.CLI, from);
    }

    public Connections.Pair exchange(String code, String verifier, String clientId, String redirect, String resource, String site, Connections.From from) {
        ConnectRequest request = code == null ? null : mapper.bySecret(AccessTokens.hash(code));
        if (request == null || request.getUserCode() != null)
            throw new OAuthException("invalid_grant", "This code is unknown or has expired. Start the sign-in again");
        boolean theirs = request.getClientId().equals(clientId) && (redirect == null || redirect.equals(request.getRedirectUri())) && Secrets.proves(verifier, request.getChallenge());
        if (request.getStatus() == ConnectRequestEnum.USED) {
            // 证明得了自己的才断开，不然谁捡到用过的 code 都能把别人的断掉
            if (theirs && request.getConnectionId() != null)
                maker.end(request.getConnectionId(), ConnectionEndEnum.REVOKED);
            throw new OAuthException("invalid_grant", "This code was already used. Start the sign-in again");
        }
        if (!request.getClientId().equals(clientId))
            throw new OAuthException("invalid_grant", "This code belongs to another program");
        if (!theirs)
            throw new OAuthException("invalid_grant", "code_verifier or redirect_uri does not match the start of this sign-in");
        if (request.getStatus() != ConnectRequestEnum.APPROVED || request.expired(new Date()))
            throw new OAuthException("invalid_grant", "This code has expired. Start the sign-in again");
        if (!ours(resource, site))
            throw new OAuthException("invalid_target", "resource must be " + site + "/mcp");
        return take(request, request.getName(), from);
    }

    /** 两边同时来领，只有一边领得到。 */
    private Connections.Pair take(ConnectRequest request, String program, Connections.From from) {
        Connections.Made made = transaction.execute(status -> {
            if (mapper.use(request.getId(), Connections.now()) == 0)
                throw new OAuthException("invalid_grant", "This was already used or taken back. Start again");
            return maker.connect(request, ProgramName.clean(program, ProgramName.PROGRAM), from);
        });
        maker.tell(made);
        return made.pair();
    }

    /** 标准里 scope 用空格隔开。 */
    public static String scope(List<TokenScopeEnum> scopes) {
        return scopes.stream().map(TokenScopeEnum::code).collect(Collectors.joining(" "));
    }
}
