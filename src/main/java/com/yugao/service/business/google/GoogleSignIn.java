package com.yugao.service.business.google;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.user.User;
import com.yugao.dto.auth.GoogleSignInDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.user.GoogleAccountMapper;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.auth.NewMember;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.TokenHandler;
import com.yugao.vo.auth.TokenInfoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;

/**
 * 用谷歌账号登录。start 给出谷歌的网址，谷歌把人送回来后 finish，第一次来的人再 join。
 * 也用来给已有的账号连上谷歌：start 时带上是谁，finish 就只连接、不登录。
 */
@Service
@RequiredArgsConstructor
public class GoogleSignIn {

    private static final String STATE = "google_state:";
    private static final String NEWCOMER = "google_newcomer:";
    private static final long STATE_MINUTES = 10;
    private static final long NEWCOMER_MINUTES = 30;
    private static final int NICKNAME = 10;
    private static final String LETTERS = "abcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GoogleSettings settings;
    private final GoogleClient google;
    private final GoogleAccountMapper accounts;
    private final RedisService redis;
    private final UserService users;
    private final NewMember newMember;
    private final TokenHandler tokens;
    private final ContentGuard contentGuard;
    private final TransactionTemplate transaction;

    /** 去谷歌之前留下的，回来时要对得上。linkTo：要连到哪个已有的账号。 */
    record Pending(String device, String nonce, String verifier, String redirectUri, Long linkTo) {}

    /** 谷歌已经确认是谁、还没起好名字的人。 */
    record Newcomer(String device, String googleId, String email) {}

    /** in 登录好了；linked 连上了；new 第一次来，要起名字；taken 这个邮箱已经有账号，要先用密码登录再去设置里连。 */
    public enum Status { in, linked, @com.fasterxml.jackson.annotation.JsonProperty("new") newcomer, taken }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Outcome(Status status, TokenInfoVO tokens, String ticket, String email, String name) {
        static Outcome in(TokenInfoVO tokens) {
            return new Outcome(Status.in, tokens, null, null, null);
        }
    }

    public boolean available() {
        return settings.keys() != null;
    }

    private GoogleClient.Keys keys() {
        GoogleClient.Keys keys = settings.keys();
        if (keys == null)
            throw new BusinessException(ResultCodeEnum.GOOGLE_OFF);
        return keys;
    }

    public String start(GoogleSignInDTO.Start dto, Long linkTo) {
        GoogleClient.Keys keys = keys();
        String state = random();
        Pending pending = new Pending(dto.symbol(), random(), random(), dto.redirectUri(), linkTo);
        redis.setObjectTemmporarilyByMinutes(STATE + state, pending, STATE_MINUTES);
        return google.signInPage(keys.clientId(), dto.redirectUri(), state, pending.nonce(), challenge(pending.verifier()), dto.lang());
    }

    public Outcome finish(GoogleSignInDTO.Finish dto) {
        GoogleClient.Keys keys = keys();
        // 只能用一次，而且要是出发的那台设备。不然别人可以骗你点一个链接，让你登进他的账号
        Pending pending = redis.takeObject(STATE + dto.state(), Pending.class);
        if (pending == null || !pending.device().equals(dto.symbol()))
            throw new BusinessException(ResultCodeEnum.GOOGLE_EXPIRED);
        GoogleClient.Person person = google.exchange(keys, dto.code(), pending.redirectUri(), pending.verifier(), pending.nonce());
        return pending.linkTo() != null ? link(pending.linkTo(), person) : enter(person, pending.device());
    }

    private Outcome link(Long userId, GoogleClient.Person person) {
        Long owner = accounts.userOf(person.id());
        if (owner != null && !owner.equals(userId))
            throw new BusinessException(ResultCodeEnum.GOOGLE_LINKED_ELSEWHERE);
        if (owner == null)
            connect(userId, person.id(), person.email());
        return new Outcome(Status.linked, null, null, person.email(), null);
    }

    /** 已经连着另一个谷歌账号的，换成这一个。 */
    private void connect(Long userId, String googleId, String email) {
        try {
            transaction.executeWithoutResult(status -> {
                accounts.unlink(userId);
                accounts.link(userId, googleId, email);
            });
        } catch (DuplicateKeyException e) { // 查完之后、写入之前，被别的账号连走了
            throw new BusinessException(ResultCodeEnum.GOOGLE_LINKED_ELSEWHERE);
        }
    }

    private Outcome enter(GoogleClient.Person person, String device) {
        Long known = accounts.userOf(person.id());
        User user = known == null ? null : users.getUserById(known);
        if (user != null) {
            accounts.updateEmail(person.id(), person.email());
            return Outcome.in(signIn(user, device));
        }
        if (known != null) // 账号已经不在了
            accounts.unlink(known);
        if (!person.verified())
            throw new BusinessException(ResultCodeEnum.GOOGLE_EMAIL_UNVERIFIED);
        User sameEmail = users.getUserByEmail(person.email());
        if (sameEmail != null) {
            // 谷歌说了算的邮箱才直接连上；他已经连着别的谷歌账号时，也不悄悄换掉
            if (!person.sure() || accounts.emailOf(sameEmail.getId()) != null)
                return new Outcome(Status.taken, null, null, person.email(), null);
            mustBeNormal(sameEmail);
            connect(sameEmail.getId(), person.id(), person.email());
            return Outcome.in(signIn(sameEmail, device));
        }
        String ticket = random();
        redis.setObjectTemmporarilyByMinutes(NEWCOMER + ticket, new Newcomer(device, person.id(), person.email()), NEWCOMER_MINUTES);
        return new Outcome(Status.newcomer, null, ticket, person.email(), nickname(person.name()));
    }

    public TokenInfoVO join(GoogleSignInDTO.Join dto) {
        keys();
        String nickname = dto.nickname().trim();
        // 先看名字行不行：不行时票还在，改一个就能接着来
        contentGuard.words(nickname);
        Newcomer newcomer = redis.takeObject(NEWCOMER + dto.ticket(), Newcomer.class);
        if (newcomer == null || !newcomer.device().equals(dto.symbol()))
            throw new BusinessException(ResultCodeEnum.GOOGLE_EXPIRED);
        if (users.existsByEmail(newcomer.email()))
            throw new BusinessException(ResultCodeEnum.EMAIL_ALERADY_REGISTERED);
        User user = new User();
        user.setUsername(username());
        user.setNickname(nickname);
        user.setEmail(newcomer.email());
        user.setHeaderUrl(dto.headerUrl());
        user.setExpPoints(0);
        user.setTitleId(1L);
        user.setStatus(StatusEnum.NORMAL);
        user.setCreateTime(new Date());
        transaction.executeWithoutResult(status -> {
            newMember.join(user);
            accounts.link(user.getId(), newcomer.googleId(), newcomer.email());
        });
        // 同一个邮箱还没激活的注册不用了
        redis.delete(RedisKeyConstants.buildRegisterEmailIntervalKey(newcomer.email()));
        return signIn(user, dto.symbol());
    }

    /** 没有密码的人断开后就进不来了，要先设一个。 */
    public void unlink(Long userId) {
        User user = users.getUserById(userId);
        if (user == null || user.getPassword() == null)
            throw new BusinessException(ResultCodeEnum.GOOGLE_NEEDS_PASSWORD);
        accounts.unlink(userId);
    }

    private TokenInfoVO signIn(User user, String device) {
        mustBeNormal(user);
        return tokens.generateAndStoreToken(user, device);
    }

    private static void mustBeNormal(User user) {
        if (user.getStatus() != StatusEnum.NORMAL)
            throw new BusinessException(ResultCodeEnum.USER_ACCOUNT_ABNORMAL);
    }

    /** 用户名别人看得到，所以不从邮箱里取。以后想用密码登录，可以在设置里改。 */
    private String username() {
        while (true) {
            StringBuilder name = new StringBuilder("user");
            for (int i = 0; i < 8; i++)
                name.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
            if (!users.existsByUsername(name.toString()))
                return name.toString();
        }
    }

    /** 昵称最多十个字，长的英文名只留前面放得下的几个词。 */
    static String nickname(String name) {
        if (name.length() <= NICKNAME)
            return name;
        int space = name.lastIndexOf(' ', NICKNAME);
        if (space > 0)
            return name.substring(0, space).trim();
        // 表情占两格，不能从中间切开
        int end = Character.isHighSurrogate(name.charAt(NICKNAME - 1)) ? NICKNAME - 1 : NICKNAME;
        return name.substring(0, end);
    }

    private static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String challenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
