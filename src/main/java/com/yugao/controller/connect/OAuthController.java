package com.yugao.controller.connect;

import com.yugao.enums.ConnectionEndEnum;
import com.yugao.service.business.connect.ConnectClients;
import com.yugao.service.business.connect.ConnectRequests;
import com.yugao.service.business.connect.Connections;
import com.yugao.service.business.connect.OAuthException;
import com.yugao.service.business.connect.SiteAddress;
import com.yugao.service.limiter.VisitorAddress;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** 命令行和 agent 自己来的几个口子，说的是标准的 OAuth。谁都能来，能不能连上由本人在网页上点。不写 consumes：格式不对时，走不到下面的 refused，回的就不是标准的错误了。 */
@RestController
@RequestMapping("/oauth")
@RequiredArgsConstructor
public class OAuthController {

    private static final String DEVICE = "urn:ietf:params:oauth:grant-type:device_code";

    private final ConnectRequests requests;
    private final Connections connections;
    private final ConnectClients clients;
    private final SiteAddress site;
    private final VisitorAddress visitors;

    private static ResponseEntity<Map<String, Object>> answer(HttpStatus status, Map<String, Object> body) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).header(HttpHeaders.PRAGMA, "no-cache").contentType(MediaType.APPLICATION_JSON).body(body);
    }

    @PostMapping("/device")
    public ResponseEntity<Map<String, Object>> device(@RequestParam Map<String, String> form, HttpServletRequest request) {
        ConnectRequests.Device device = requests.device(form, visitors.of(request));
        String page = site.of(request) + "/connect/ok";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("device_code", device.deviceCode());
        body.put("user_code", device.userCode());
        body.put("verification_uri", page);
        body.put("verification_uri_complete", page + "?code=" + device.userCode());
        body.put("expires_in", device.seconds());
        body.put("interval", device.interval());
        return answer(HttpStatus.OK, body);
    }

    /** 浏览器会来这里，所以不回 JSON，总是带到一个看得懂的网页。 */
    @GetMapping("/authorize")
    public ResponseEntity<Void> authorize(@RequestParam Map<String, String> query, HttpServletRequest request) {
        ConnectRequests.Start start = requests.authorize(query, site.of(request), visitors.of(request));
        String to = start.to() != null ? start.to() : "/connect/ok?" + (start.ask() != null ? "ask=" + start.ask() : "problem=" + URLEncoder.encode(start.problem(), StandardCharsets.UTF_8));
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).header(HttpHeaders.LOCATION, to).header("Referrer-Policy", "no-referrer").build();
    }

    @PostMapping("/token")
    public ResponseEntity<Map<String, Object>> token(@RequestParam Map<String, String> form, HttpServletRequest request) {
        String grant = need(form, "grant_type"), client = need(form, "client_id"), here = site.of(request);
        Connections.From from = Connections.From.of(visitors.of(request), request.getHeader(HttpHeaders.USER_AGENT), request.getHeader("X-Forwarded-For") != null);
        Connections.Pair pair = switch (grant) {
            case DEVICE -> requests.poll(need(form, "device_code"), client, from);
            case "authorization_code" -> requests.exchange(need(form, "code"), form.get("code_verifier"), client, form.get("redirect_uri"), form.get("resource"), here, from);
            case "refresh_token" -> connections.refresh(need(form, "refresh_token"), client, from, here);
            default -> throw new OAuthException("unsupported_grant_type", "Use authorization_code, refresh_token or " + DEVICE);
        };
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("access_token", pair.access());
        body.put("token_type", "Bearer");
        body.put("expires_in", pair.seconds());
        // 没有的话，它接着用手里原来的那个（RFC 6749 第 6 节）
        if (pair.refresh() != null)
            body.put("refresh_token", pair.refresh());
        body.put("scope", ConnectRequests.scope(pair.scopes()));
        body.put("approve_by", pair.approveBy().toInstant().toString());
        return answer(HttpStatus.OK, body);
    }

    private static String need(Map<String, String> form, String key) {
        String value = form.get(key);
        if (value == null || value.isEmpty())
            throw new OAuthException("invalid_request", key + " is missing");
        return value;
    }

    /** 认不认得都回 200，标准里这么定的。 */
    @PostMapping("/revoke")
    public ResponseEntity<Map<String, Object>> revoke(@RequestParam Map<String, String> form) {
        connections.revoke(need(form, "token"), form.get("client_id"));
        return answer(HttpStatus.OK, Map.of());
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody ConnectClients.Wanted wanted) {
        ConnectClients.Client client = clients.register(wanted);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("client_id", client.id());
        body.put("client_id_issued_at", System.currentTimeMillis() / 1000);
        body.put("client_name", client.name());
        body.put("redirect_uris", client.redirects());
        body.put("grant_types", new String[]{"authorization_code", "refresh_token"});
        body.put("response_types", new String[]{"code"});
        body.put("token_endpoint_auth_method", "none");
        return answer(HttpStatus.CREATED, body);
    }

    @ExceptionHandler(OAuthException.class)
    ResponseEntity<Map<String, Object>> refused(OAuthException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", e.getError());
        body.put("error_description", e.getMessage());
        ConnectionEndEnum reason = e.getReason();
        if (reason != null)
            body.put("reason", reason.code());
        return answer(HttpStatus.BAD_REQUEST, body);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<Map<String, Object>> unreadable() {
        return refused(new OAuthException("invalid_request", "Send /oauth/register as application/json and the others as application/x-www-form-urlencoded"));
    }
}
