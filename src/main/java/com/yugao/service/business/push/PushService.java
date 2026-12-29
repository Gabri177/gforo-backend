package com.yugao.service.business.push;

import com.yugao.util.content.PlainText;
import com.yugao.service.business.connect.SiteAddress;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.system.SystemSetting;
import com.yugao.domain.user.User;
import com.yugao.dto.user.PushSubscriptionDTO;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.mapper.user.PushMapper;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.handler.UserHandler;
import com.yugao.util.security.SecretCipher;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 手机和电脑浏览器的推送。只推对方多半想马上知道的：回复、@、收藏的帖子有人回、私信、管理员处理。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushService {

    private static final String KEYS = "push.keys";
    /** 只往浏览器厂商的推送服务发。地址是用户的浏览器给的，不限制的话能借我们的服务器去访问别的地方 */
    private static final List<String> SERVICES = List.of("fcm.googleapis.com", ".push.apple.com", ".push.services.mozilla.com", ".notify.windows.com");

    private final PushMapper mapper;
    private final SystemSettingMapper settings;
    private final SecretCipher cipher;
    private final ObjectMapper json;
    private final UserHandler userHandler;
    private final Anonymity anonymity;
    private final CommentService commentService;
    private final SiteAddress site;

    /** 只给测试用：再放行几个地址，逗号分开 */
    @Value("${gforo.push.test-origins:}")
    private List<String> testOrigins;

    private volatile KeyPair keys;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final ExecutorService later = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(5000), task -> {
        Thread thread = new Thread(task, "push");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.DiscardOldestPolicy());

    /** 第一次用时生成一对钥匙，加密存在数据库里。换了钥匙，大家要重新打开推送。 */
    private KeyPair keys() throws GeneralSecurityException {
        if (keys != null)
            return keys;
        synchronized (this) {
            if (keys != null)
                return keys;
            SystemSetting saved = settings.selectById(KEYS);
            String plain = saved == null ? null : cipher.decrypt(saved.getSettingValue());
            if (plain == null) {
                KeyPair fresh = WebPush.newKeys();
                Base64.Encoder encoder = Base64.getEncoder();
                settings.upsert(KEYS, cipher.encrypt(encoder.encodeToString(fresh.getPrivate().getEncoded()) + "|" + encoder.encodeToString(fresh.getPublic().getEncoded())), null);
                // 两台后端同时第一次启动时，以数据库里最后那份为准
                plain = cipher.decrypt(settings.selectById(KEYS).getSettingValue());
            }
            String[] parts = plain.split("\\|");
            KeyFactory factory = KeyFactory.getInstance("EC");
            return keys = new KeyPair(factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(parts[1]))),
                    factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(parts[0]))));
        }
    }

    public String publicKey() {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(WebPush.raw((ECPublicKey) keys().getPublic()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to prepare the push keys", e);
        }
    }

    private boolean allowed(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost();
            if (host == null || uri.getRawUserInfo() != null)
                return false;
            if (testOrigins.stream().anyMatch(origin -> !origin.isBlank() && endpoint.startsWith(origin.trim() + "/")))
                return true;
            return "https".equals(uri.getScheme()) && (uri.getPort() == -1 || uri.getPort() == 443)
                    && SERVICES.stream().anyMatch(service -> service.startsWith(".") ? host.endsWith(service) : host.equals(service));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public void subscribe(Long userId, PushSubscriptionDTO dto) {
        if (!allowed(dto.getEndpoint()))
            throw new BusinessException(ResultCodeEnum.PUSH_NOT_SUPPORTED);
        try {
            WebPush.encrypt(new byte[]{1}, dto.getP256dh(), dto.getAuth());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        }
        mapper.save(userId, dto.getEndpoint(), dto.getP256dh(), dto.getAuth(), "en".equals(dto.getLang()) ? "en" : "zh");
    }

    public void unsubscribe(Long userId, String endpoint) {
        mapper.delete(userId, endpoint);
    }

    public void forget(Long userId) {
        mapper.deleteAll(userId);
    }

    /** 新通知存好后调用。点赞、关注、砖这些不急，不推。 */
    public void notified(Notification not) {
        if (not.getTargetId() == null || not.getTargetId() == 0 || not.getType() == null)
            return;
        String zh, en;
        switch (not.getType()) {
            case COMMENT_POST, COMMENT_COMMENT -> { zh = "%s 回复了你"; en = "%s replied to you"; }
            case MENTION -> { zh = "%s 提到了你"; en = "%s mentioned you"; }
            case FAVORITE -> { zh = "你收藏的帖子，%s 回复了"; en = "%s replied to a post you saved"; }
            case ADMIN -> {
                if (not.getEntityType() == EntityTypeEnum.TITLE) return;
                zh = "管理员给你发了通知"; en = "A moderator sent you a notice";
            }
            default -> { return; }
        }
        later.execute(() -> {
            String body = "";
            Long post = not.getEntityType() == EntityTypeEnum.POST ? not.getEntityId() : null;
            if (not.getEntityType() == EntityTypeEnum.COMMENT && not.getEntityId() != null) {
                Comment comment = commentService.findCommentById(not.getEntityId());
                body = comment == null ? "" : excerpt(comment.getContent());
                post = comment == null ? null : comment.getPostId();
            }
            boolean hidden = anonymity.hides(post);
            String name = hidden ? "" : name(not.getSenderId());
            deliver(new PushAdded(not.getTargetId(), zh.formatted(hidden ? "有人" : name), en.formatted(hidden ? "Someone" : name), body, "/notifications?from=" + not.getId(), "n" + not.getId()));
        });
    }

    /** 锁屏上别人也看得到，所以私信只说是谁发的，不写内容。 */
    public void messaged(Long from, Long to) {
        later.execute(() -> {
            String name = name(from);
            deliver(new PushAdded(to, name + " 给你发了私信", name + " sent you a message", "", "/messages/" + from, "dm" + from));
        });
    }

    private String name(Long userId) {
        User user = userId == null ? null : userHandler.getUser(userId);
        if (user == null)
            return "";
        return user.getNickname() == null || user.getNickname().isBlank() ? user.getUsername() : user.getNickname();
    }

    /** 去掉图片、网址和排版符号，只留一小段字。 */
    static String excerpt(String content) {
        return PlainText.start(content, 80);
    }

    private void deliver(PushAdded push) {
        for (PushMapper.Row row : mapper.of(push.userId())) {
            try {
                URI uri = URI.create(row.endpoint());
                byte[] body = json.writeValueAsBytes(Map.of("title", "en".equals(row.lang()) ? push.enTitle() : push.zhTitle(),
                        "body", push.body(), "url", push.url(), "tag", push.tag()));
                // 联系方式按规定要写，用网站的网址
                String home = site.own();
                String contact = home.startsWith("https://") ? home : "mailto:webmaster@example.com";
                HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                        .header("Content-Encoding", "aes128gcm").header("Content-Type", "application/octet-stream")
                        .header("TTL", "86400").header("Urgency", "normal")
                        .header("Authorization", WebPush.authorization(uri, contact, keys()))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(WebPush.encrypt(body, row.p256dh(), row.auth()))).build();
                int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                // 对方关掉了推送，或者换了浏览器
                if (status == 404 || status == 410)
                    mapper.deleteById(row.id());
                else if (status >= 300)
                    log.warn("推送服务 {} 返回 {}", uri.getHost(), status);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("推送没发出去：{}", e.toString());
            }
        }
    }

    @PreDestroy
    void stop() {
        later.shutdownNow();
    }
}
