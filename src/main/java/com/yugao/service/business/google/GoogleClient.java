package com.yugao.service.business.google;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 和谷歌打交道的都在这里：登录页的网址，以及用一次性的 code 换回“这个人是谁”。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GoogleClient {

    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    /** 两边的钟可以差这么多秒 */
    private static final long CLOCK_SKEW = 60;

    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    /** 平时不用改，测试时可以指向假的谷歌 */
    @Value("${gforo.google.sign-in-url:https://accounts.google.com/o/oauth2/v2/auth}")
    private String signInUrl;
    @Value("${gforo.google.token-url:https://oauth2.googleapis.com/token}")
    private String tokenUrl;

    /** 站长在谷歌那边申请来的一对。 */
    public record Keys(String clientId, String secret) {
        @Override
        public String toString() {
            return "Keys[" + clientId + "]";
        }
    }

    /** sure：这个邮箱归谷歌管，谷歌说是他的就一定是他的。别家的邮箱，谷歌只在他注册那天核实过。 */
    public record Person(String id, String email, boolean verified, boolean sure, String name) {}

    private record Answer(int status, JsonNode body) {
        String error() {
            return body.path("error").asText("");
        }
    }

    public String signInPage(String clientId, String redirectUri, String state, String nonce, String challenge, String lang) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("client_id", clientId);
        query.put("redirect_uri", redirectUri);
        query.put("response_type", "code");
        query.put("scope", "openid email profile");
        query.put("state", state);
        query.put("nonce", nonce);
        query.put("code_challenge", challenge);
        query.put("code_challenge_method", "S256");
        // 有好几个谷歌账号的人，每次都能选用哪个
        query.put("prompt", "select_account");
        if (lang != null)
            query.put("hl", lang);
        return signInUrl + "?" + form(query);
    }

    /** code 只能用一次，而且要配上开始时留在后端的 verifier，别人截到也没用。 */
    public Person exchange(Keys keys, String code, String redirectUri, String verifier, String nonce) {
        Answer answer = post(Map.of(
                "grant_type", "authorization_code", "code", code, "redirect_uri", redirectUri, "code_verifier", verifier,
                "client_id", keys.clientId(), "client_secret", keys.secret()));
        if (answer.status() != 200) {
            log.warn("Google did not accept a sign-in: {} {}", answer.status(), answer.error());
            throw new BusinessException(rejectsKeys(answer) ? ResultCodeEnum.GOOGLE_REJECTED : ResultCodeEnum.GOOGLE_EXPIRED);
        }
        return person(claims(answer.body().path("id_token").asText("")), keys.clientId(), nonce);
    }

    /** 拿一个假的 code 去问：谷歌先看这对密钥对不对，再看 code，所以不用真的登录就能知道填得对不对。 */
    public void check(Keys keys, String redirectUri) {
        Answer answer = post(Map.of(
                "grant_type", "authorization_code", "code", "check", "redirect_uri", redirectUri,
                "client_id", keys.clientId(), "client_secret", keys.secret()));
        if (rejectsKeys(answer))
            throw new BusinessException(ResultCodeEnum.GOOGLE_REJECTED);
    }

    private static boolean rejectsKeys(Answer answer) {
        return Set.of("invalid_client", "unauthorized_client").contains(answer.error());
    }

    private Answer post(Map<String, String> fields) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(tokenUrl)).timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/x-www-form-urlencoded").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 500)
                return new Answer(response.statusCode(), json.readTree(response.body()));
            log.warn("Google answered {}", response.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            log.warn("Cannot reach Google: {}", e.toString());
        }
        throw new BusinessException(ResultCodeEnum.GOOGLE_UNREACHABLE);
    }

    private static String form(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    /**
     * 这份资料是后端自己通过加密连接向谷歌要来的，没经过浏览器，所以按 OpenID Connect 3.1.3.7 不用再验签名。
     */
    private JsonNode claims(String idToken) {
        try {
            return json.readTree(Base64.getUrlDecoder().decode(idToken.split("\\.")[1]));
        } catch (IOException | RuntimeException e) {
            log.warn("Google sent an unreadable id_token");
            throw new BusinessException(ResultCodeEnum.GOOGLE_EXPIRED);
        }
    }

    private static Person person(JsonNode claims, String clientId, String nonce) {
        String id = claims.path("sub").asText("");
        String email = claims.path("email").asText("").trim();
        boolean ours = ISSUERS.contains(claims.path("iss").asText())
                && clientId.equals(claims.path("aud").asText())
                && nonce.equals(claims.path("nonce").asText())
                && claims.path("exp").asLong() > System.currentTimeMillis() / 1000 - CLOCK_SKEW;
        if (!ours || id.isEmpty() || email.isEmpty()) {
            log.warn("Google sent an id_token that is not for this sign-in");
            throw new BusinessException(ResultCodeEnum.GOOGLE_EXPIRED);
        }
        boolean verified = claims.path("email_verified").asBoolean(false);
        boolean sure = verified && (email.toLowerCase().endsWith("@gmail.com") || claims.hasNonNull("hd"));
        return new Person(id, email, verified, sure, claims.path("name").asText("").trim());
    }
}
