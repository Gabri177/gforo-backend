package com.yugao.service.business.token;

import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.token.AccessToken;
import com.yugao.domain.user.User;
import com.yugao.dto.token.NewTokenDTO;
import com.yugao.enums.ConnectionEndEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.enums.TokenActionEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.token.AccessTokenMapper;
import com.yugao.security.TokenUser;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.connect.Connections;
import com.yugao.service.business.open.Bookmarks;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.vo.token.TokenVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 每个人自己申请的令牌，给命令行工具和 agent 用。数据库里只有哈希，丢了只能重新申请。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessTokens {

    public static final String PREFIX = "gf_";
    /** 每人最多这么多个，过期了没删的也算 */
    public static final int MAX = 10;
    /** 43 个字母或数字，超过 256 位，猜不出来，所以用普通的哈希就够 */
    private static final int LENGTH = 43;
    private static final String LETTERS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final Pattern SHAPE = Pattern.compile(PREFIX + "[0-9A-Za-z]{" + LENGTH + "}");
    private static final SecureRandom RANDOM = new SecureRandom();
    /** 每个令牌留多少条记录，页面上给看多少条 */
    private static final int KEPT = 50, SHOWN = 10;
    /** 一直在用的话，隔这么久才记一次最近使用 */
    private static final Duration USED_EVERY = Duration.ofMinutes(1);

    private final AccessTokenMapper mapper;
    private final UserHandler userHandler;
    private final PermissionHandler permissionHandler;
    private final ContentGuard contentGuard;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transaction;
    private final Connections connections;
    private final Bookmarks bookmarks;

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String random() {
        return PREFIX + RANDOM.ints(LENGTH, 0, LETTERS.length()).mapToObj(i -> String.valueOf(LETTERS.charAt(i))).collect(Collectors.joining());
    }

    // —— 主人自己管理
    public TokenVO.Created create(Long me, NewTokenDTO dto) {
        String name = dto.getName().strip();
        // 会写在代发的内容旁边，别人看得到
        contentGuard.words(name);
        String raw = random();
        AccessToken token = new AccessToken();
        token.setUserId(me);
        token.setName(name);
        token.setTokenHash(hash(raw));
        token.setHint(raw.substring(raw.length() - 4));
        token.setScopes(TokenScopeEnum.join(dto.getScopes()));
        token.setCreateTime(new Date());
        if (dto.getDays() != null)
            token.setExpireTime(Date.from(Instant.now().plus(Duration.ofDays(dto.getDays()))));
        transaction.executeWithoutResult(status -> {
            mapper.queue(me);
            if (mapper.count(me) >= MAX)
                throw new BusinessException(ResultCodeEnum.TOKEN_LIMIT);
            mapper.insert(token);
        });
        return new TokenVO.Created(raw, show(token, List.of()));
    }

    public List<TokenVO> of(Long me) {
        List<AccessToken> tokens = mapper.of(me);
        if (tokens.isEmpty())
            return List.of();
        Map<Long, List<TokenVO.Did>> did = mapper.logs(tokens.stream().map(AccessToken::getId).toList(), SHOWN).stream()
                .collect(Collectors.groupingBy(AccessTokenMapper.Log::tokenId,
                        Collectors.mapping(log -> new TokenVO.Did(log.action(), log.targetId(), log.detail(), log.createTime()), Collectors.toList())));
        return tokens.stream().map(token -> show(token, did.getOrDefault(token.getId(), List.of()))).toList();
    }

    private static TokenVO show(AccessToken token, List<TokenVO.Did> recent) {
        return new TokenVO(token.getId(), token.getName(), token.getHint(), TokenScopeEnum.parse(token.getScopes()), token.getCreateTime(),
                token.getExpireTime(), token.expired(), token.getLastUsedTime(), token.getLastUsedIp(), recent);
    }

    /** 马上失效，开着的连接也断开。 */
    public void revoke(Long me, Long id) {
        AccessToken token = mapper.selectById(id);
        // 连接的那些在“连接”页断开
        if (token == null || !token.getUserId().equals(me) || token.getConnectionId() != null)
            throw new BusinessException(ResultCodeEnum.TOKEN_NOT_FOUND);
        mapper.deleteById(id);
        mapper.forget(id);
        bookmarks.forget("t:" + id);
        disconnect(redis, "t" + id);
    }

    /** 改密码多半是怕别人在用，令牌和连接也全部作废。 */
    public void revokeAll(Long userId) {
        connections.endAll(userId, ConnectionEndEnum.PASSWORD);
        for (AccessToken token : mapper.of(userId))
            revoke(userId, token.getId());
    }

    /** 账号停用或注销了。令牌还在，但用不了，恢复以后不用重新申请；连接要本人重新点一次。 */
    public void suspend(Long userId) {
        connections.endAll(userId, ConnectionEndEnum.DISABLED);
        disconnect(redis, "u" + userId);
    }

    /** t 开头的是一个令牌，u 开头的是一个人的全部。 */
    public static void disconnect(StringRedisTemplate redis, String who) {
        try {
            redis.convertAndSend(RedisKeyConstants.TOKEN_STREAM, who);
        } catch (RuntimeException e) {
            // 没通知到也不要紧，每条连接送东西之前都会再查一次
            log.warn("没能通知断开 {}：{}", who, e.getMessage());
        }
    }

    // —— 拿令牌来的
    /** 认出是谁。作废的、过期的，或者账号停用了，都返回 null。 */
    public TokenUser authenticate(String raw) {
        if (raw == null || !SHAPE.matcher(raw).matches())
            return null;
        String hash = hash(raw);
        AccessToken token = mapper.byHash(hash);
        // 刚被刷新换掉的，或者是另外开着的窗口的
        if (token == null)
            return accept(mapper.byOtherHash(hash, new Date()));
        if (token.expired())
            return null;
        if (Boolean.TRUE.equals(token.getUnused()))
            mapper.firstUse(token.getId(), hash);
        return accept(token);
    }

    /** 开着的连接，隔一阵子再看一次还算不算数。 */
    public TokenUser recheck(Long tokenId) {
        AccessToken token = mapper.selectById(tokenId);
        return token == null || token.over() ? null : accept(token);
    }

    private TokenUser accept(AccessToken token) {
        if (token == null)
            return null;
        User user = userHandler.getUser(token.getUserId());
        if (user == null || user.getStatus() != StatusEnum.NORMAL)
            return null;
        return new TokenUser(user.getId(), user.getUsername(), token, permissionHandler.getPermissionCodesByUserId(user.getId()));
    }

    public void used(TokenUser user, String address) {
        try {
            Date now = new Date();
            mapper.used(user.getTokenId(), address, now, new Date(now.getTime() - USED_EVERY.toMillis()));
        } catch (RuntimeException e) {
            log.warn("令牌 {} 的使用时间没记上：{}", user.getTokenId(), e.getMessage());
        }
    }

    /** 记一件替主人做过的事。私信只记发给谁，不记内容。 */
    public void did(TokenUser user, TokenActionEnum action, Long target, String detail) {
        try {
            String text = detail == null || detail.codePointCount(0, detail.length()) <= 80 ? detail : detail.substring(0, detail.offsetByCodePoints(0, 80));
            mapper.log(user.getTokenId(), action, target, text, new Date());
            mapper.trim(user.getTokenId(), KEPT);
        } catch (RuntimeException e) {
            log.warn("令牌 {} 做的事没记上：{}", user.getTokenId(), e.getMessage());
        }
    }
}
