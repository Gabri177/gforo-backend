package com.yugao.service.business.google;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.yugao.domain.system.SystemSetting;
import com.yugao.domain.user.User;
import com.yugao.dto.auth.GoogleSignInDTO;
import com.yugao.dto.system.GoogleSettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.mapper.user.GoogleAccountMapper;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.auth.NewMember;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.TokenHandler;
import com.yugao.util.security.SecretCipher;
import com.yugao.vo.auth.TokenInfoVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 对着一个本机的假谷歌跑完整个登录，不依赖数据库和 Redis，可以单独运行 */
class GoogleSignInTest {

    private static final String ID = "123-abc.apps.googleusercontent.com";
    private static final String BACK = "http://localhost:3000/auth/google/callback";

    @TempDir
    Path dir;

    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, SystemSetting> table = new HashMap<>();
    private final Map<String, Object> redisData = new HashMap<>();
    private final GoogleAccountMapper accounts = mock(GoogleAccountMapper.class);
    private final UserService users = mock(UserService.class);
    private final NewMember newMember = mock(NewMember.class);
    private final TokenHandler tokens = mock(TokenHandler.class);
    private HttpServer fake;
    private GoogleSettings settings;
    private GoogleSignIn google;
    /** 谷歌说这个人是谁，每个测试自己改 */
    private final Map<String, Object> person = new HashMap<>(Map.of("sub", "g-1", "email", "kim@gmail.com", "email_verified", true, "name", "Kim"));
    /** 上一次去谷歌时网址里带的，假谷歌要核对 */
    private Map<String, String> asked = Map.of();

    @BeforeEach
    void setUp() throws Exception {
        fake = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        fake.createContext("/token", exchange -> {
            Map<String, String> form = Arrays.stream(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&"))
                    .map(pair -> pair.split("=", 2)).collect(Collectors.toMap(pair -> pair[0], pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
            Map<String, Object> answer;
            int status = 400;
            if (!ID.equals(form.get("client_id")) || !"right".equals(form.get("client_secret"))) {
                answer = Map.of("error", "invalid_client");
                status = 401;
            } else if (!"good".equals(form.get("code")) || !GoogleSignIn.challenge(form.get("code_verifier")).equals(asked.get("code_challenge"))
                    || !form.get("redirect_uri").equals(asked.get("redirect_uri"))) {
                answer = Map.of("error", "invalid_grant");
            } else {
                Map<String, Object> claims = new HashMap<>(Map.of("iss", "https://accounts.google.com", "aud", ID, "exp", System.currentTimeMillis() / 1000 + 3600, "nonce", asked.get("nonce")));
                claims.putAll(person);
                answer = Map.of("id_token", "x." + Base64.getUrlEncoder().withoutPadding().encodeToString(json.writeValueAsBytes(claims)) + ".x");
                status = 200;
            }
            byte[] body = json.writeValueAsBytes(answer);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        fake.start();

        SystemSettingMapper mapper = mock(SystemSettingMapper.class);
        when(mapper.selectById(any())).thenAnswer(call -> table.get((String) call.getArgument(0)));
        when(mapper.upsert(anyString(), any(), any())).thenAnswer(call -> {
            SystemSetting row = new SystemSetting();
            row.setSettingKey(call.getArgument(0));
            row.setSettingValue(call.getArgument(1));
            table.put(row.getSettingKey(), row);
            return 1;
        });
        GoogleClient client = new GoogleClient(json);
        ReflectionTestUtils.setField(client, "signInUrl", "https://accounts.google.com/o/oauth2/v2/auth");
        ReflectionTestUtils.setField(client, "tokenUrl", "http://localhost:" + fake.getAddress().getPort() + "/token");
        TransactionTemplate transaction = new TransactionTemplate(mock(PlatformTransactionManager.class));
        settings = new GoogleSettings(mapper, new SecretCipher(dir.resolve("k").toString()), client, transaction);

        RedisService redis = mock(RedisService.class);
        doAnswer(call -> redisData.put(call.getArgument(0), call.getArgument(1))).when(redis).setObjectTemmporarilyByMinutes(anyString(), any(), anyLong());
        when(redis.takeObject(anyString(), any())).thenAnswer(call -> redisData.remove((String) call.getArgument(0)));
        when(tokens.generateAndStoreToken(any(), any())).thenReturn(new TokenInfoVO());
        // 查不到时数据库给的是 null，mock 默认给 0
        when(accounts.userOf(any())).thenReturn(null);
        google = new GoogleSignIn(settings, client, accounts, redis, users, newMember, tokens, mock(ContentGuard.class), transaction);
    }

    @AfterEach
    void tearDown() {
        fake.stop(0);
    }

    private static ResultCodeEnum refused(Runnable what) {
        return assertThrows(BusinessException.class, what::run).getResultCode();
    }

    private void turnOn() {
        settings.save(new GoogleSettingDTO(true, ID, "right", BACK), 1L);
    }

    private GoogleSignInDTO.Finish goAndComeBack(String device, Long linkTo) {
        String url = google.start(new GoogleSignInDTO.Start(device, BACK, "en"), linkTo);
        asked = UriComponentsBuilder.fromUriString(url).build().getQueryParams().toSingleValueMap().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> URLDecoder.decode(entry.getValue(), StandardCharsets.UTF_8)));
        return new GoogleSignInDTO.Finish(device, asked.get("state"), "good");
    }

    private User member(long id, String email) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setStatus(StatusEnum.NORMAL);
        when(users.getUserById(id)).thenReturn(user);
        when(users.getUserByEmail(email)).thenReturn(user);
        return user;
    }

    @Test
    void wrongKeysAreNotSavedAndTheSecretIsNeverShown() {
        assertFalse(google.available());
        assertEquals(ResultCodeEnum.GOOGLE_REJECTED, refused(() -> settings.save(new GoogleSettingDTO(true, ID, "wrong", BACK), 1L)));
        assertEquals(ResultCodeEnum.GOOGLE_SECRET_REQUIRED, refused(() -> settings.save(new GoogleSettingDTO(true, ID, "", BACK), 1L)));
        assertEquals(ResultCodeEnum.PARAMETER_ERROR, refused(() -> settings.save(new GoogleSettingDTO(true, "not-an-id", "right", BACK), 1L)));
        assertTrue(table.isEmpty());

        turnOn();
        assertTrue(google.available());
        assertFalse(table.get(GoogleSettings.CLIENT_SECRET).getSettingValue().contains("right"));
        assertFalse((settings.view() + "" + settings.keys() + new GoogleSettingDTO(true, ID, "right", BACK)).contains("right"));

        // 关掉再打开，不用重新填；换了 ID 就要
        settings.save(new GoogleSettingDTO(false, ID, "", BACK), 1L);
        assertEquals(ResultCodeEnum.GOOGLE_OFF, refused(() -> google.start(new GoogleSignInDTO.Start("d", BACK, null), null)));
        settings.save(new GoogleSettingDTO(true, ID, "", BACK), 1L);
        assertEquals("right", settings.keys().secret());
        assertEquals(ResultCodeEnum.GOOGLE_SECRET_REQUIRED, refused(() -> settings.save(new GoogleSettingDTO(true, "x" + ID, "", BACK), 1L)));
    }

    @Test
    void googleBeingDownIsToldApartFromAWrongSecret() {
        fake.stop(0);
        assertEquals(ResultCodeEnum.GOOGLE_UNREACHABLE, refused(this::turnOn));
    }

    @Test
    void aKnownPersonGoesStraightIn() {
        turnOn();
        User kim = member(7, "old@example.com");
        when(accounts.userOf("g-1")).thenReturn(7L);
        assertEquals(GoogleSignIn.Status.in, google.finish(goAndComeBack("d", null)).status());
        verify(tokens).generateAndStoreToken(kim, "d");

        kim.setStatus(StatusEnum.DISABLED);
        assertEquals(ResultCodeEnum.USER_ACCOUNT_ABNORMAL, refused(() -> google.finish(goAndComeBack("d", null))));
        verify(tokens, times(1)).generateAndStoreToken(any(), any());
    }

    @Test
    void theWayBackWorksOnceAndOnlyOnTheSameDevice() {
        turnOn();
        member(7, "kim@gmail.com");
        when(accounts.userOf("g-1")).thenReturn(7L);
        GoogleSignInDTO.Finish back = goAndComeBack("mine", null);
        assertEquals(ResultCodeEnum.GOOGLE_EXPIRED, refused(() -> google.finish(new GoogleSignInDTO.Finish("theirs", back.state(), back.code()))));
        assertEquals(ResultCodeEnum.GOOGLE_EXPIRED, refused(() -> google.finish(back)));

        GoogleSignInDTO.Finish again = goAndComeBack("mine", null);
        assertEquals(GoogleSignIn.Status.in, google.finish(again).status());
        assertEquals(ResultCodeEnum.GOOGLE_EXPIRED, refused(() -> google.finish(again)));
        verify(tokens, times(1)).generateAndStoreToken(any(), any());
    }

    @Test
    void anAnswerMeantForSomeoneElseIsRefused() {
        turnOn();
        for (Map<String, Object> wrong : List.<Map<String, Object>>of(Map.of("nonce", "other"), Map.of("aud", "other"), Map.of("iss", "https://evil.example"), Map.of("exp", 1))) {
            person.putAll(wrong);
            assertEquals(ResultCodeEnum.GOOGLE_EXPIRED, refused(() -> google.finish(goAndComeBack("d", null))), wrong.toString());
            wrong.keySet().forEach(person::remove);
        }
        verifyNoInteractions(tokens);
    }

    @Test
    void anExistingAccountIsLinkedOnlyWhenGoogleOwnsTheAddress() {
        turnOn();
        User kim = member(7, "kim@gmail.com");
        assertEquals(GoogleSignIn.Status.in, google.finish(goAndComeBack("d", null)).status());
        verify(accounts).link(7L, "g-1", "kim@gmail.com");
        verify(tokens).generateAndStoreToken(kim, "d");

        // 别家的邮箱，谷歌说了不算
        person.putAll(Map.of("sub", "g-2", "email", "lee@example.com"));
        member(8, "lee@example.com");
        GoogleSignIn.Outcome taken = google.finish(goAndComeBack("d", null));
        assertEquals(GoogleSignIn.Status.taken, taken.status());
        assertEquals("lee@example.com", taken.email());
        assertNull(taken.tokens());
        verify(accounts, never()).link(eq(8L), any(), any());

        // 已经连着别的谷歌账号的，不悄悄换掉
        person.putAll(Map.of("sub", "g-3", "email", "kim@gmail.com"));
        when(accounts.emailOf(7L)).thenReturn("other@gmail.com");
        assertEquals(GoogleSignIn.Status.taken, google.finish(goAndComeBack("d", null)).status());
    }

    @Test
    void aNewPersonPicksANameThenIsIn() {
        turnOn();
        person.put("name", "Alexandra Constantinopoulos");
        GoogleSignIn.Outcome outcome = google.finish(goAndComeBack("d", null));
        assertEquals(GoogleSignIn.Status.newcomer, outcome.status());
        assertEquals("Alexandra", outcome.name());
        verifyNoInteractions(newMember, tokens);

        assertEquals(ResultCodeEnum.GOOGLE_EXPIRED, refused(() -> google.join(new GoogleSignInDTO.Join("d", "guess", "小明", "/avatars/3.svg"))));
        google.join(new GoogleSignInDTO.Join("d", outcome.ticket(), " 小明 ", "/avatars/3.svg"));
        ArgumentCaptor<User> user = ArgumentCaptor.forClass(User.class);
        verify(newMember).join(user.capture());
        assertEquals("小明", user.getValue().getNickname());
        assertEquals("kim@gmail.com", user.getValue().getEmail());
        assertNull(user.getValue().getPassword());
        assertTrue(user.getValue().getUsername().matches("user[a-z0-9]{8}"));
        assertEquals(ResultCodeEnum.GOOGLE_EXPIRED, refused(() -> google.join(new GoogleSignInDTO.Join("d", outcome.ticket(), "小明", "/avatars/3.svg"))));
    }

    @Test
    void anUnverifiedAddressCannotJoin() {
        turnOn();
        person.put("email_verified", false);
        assertEquals(ResultCodeEnum.GOOGLE_EMAIL_UNVERIFIED, refused(() -> google.finish(goAndComeBack("d", null))));
    }

    @Test
    void linkingDoesNotSignInAndCannotTakeSomeoneElses() {
        turnOn();
        assertEquals(GoogleSignIn.Status.linked, google.finish(goAndComeBack("d", 9L)).status());
        verify(accounts).link(9L, "g-1", "kim@gmail.com");
        verifyNoInteractions(tokens);

        when(accounts.userOf("g-1")).thenReturn(9L);
        assertEquals(ResultCodeEnum.GOOGLE_LINKED_ELSEWHERE, refused(() -> google.finish(goAndComeBack("d", 10L))));
    }

    @Test
    void someoneWithoutAPasswordCannotLockThemselvesOut() {
        User kim = member(7, "kim@gmail.com");
        assertEquals(ResultCodeEnum.GOOGLE_NEEDS_PASSWORD, refused(() -> google.unlink(7L)));
        kim.setPassword("hash");
        google.unlink(7L);
        verify(accounts).unlink(7L);
    }

    @Test
    void longNamesAreCutBetweenWords() {
        assertEquals("Kim", GoogleSignIn.nickname("Kim"));
        assertEquals("Mary Jane", GoogleSignIn.nickname("Mary Jane Watson"));
        assertEquals("Wolfeschle", GoogleSignIn.nickname("Wolfeschlegel"));
        assertEquals("123456789", GoogleSignIn.nickname("123456789\uD83D\uDE00x"));
    }
}
