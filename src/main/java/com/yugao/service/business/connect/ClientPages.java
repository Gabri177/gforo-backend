package com.yugao.service.business.connect;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 有的程序用一个网址当自己的编号，那个网址上写着它叫什么、能回到哪里（Client ID Metadata Document）。
 * 网址是别人给的，所以只去外面的 https，不跟着跳转，不等太久，也不多读。
 */
@Slf4j
@Component
class ClientPages {

    private static final int MAX_BYTES = 64 * 1024, MOST_FAILED = 1000;
    /** 每去读一个，就占着一个正在办的请求。只给它们留这么多，那边再慢也占不满 */
    static final int AT_ONCE = 12;
    /** 从查地址到读完，一共等这么久 */
    private static final Duration WHOLE = Duration.ofSeconds(6);
    private static final Duration FORGET = Duration.ofMinutes(3);
    private static final Duration SHORTEST = Duration.ofMinutes(5), USUAL = Duration.ofHours(1), LONGEST = Duration.ofDays(1);
    private static final Pattern MAX_AGE = Pattern.compile("(?:^|[ ,])max-age=(\\d{1,9})");

    private final ObjectMapper json;
    private final Duration patience;
    private final Semaphore room = new Semaphore(AT_ONCE);
    /** 刚才没读到的，到什么时候再去 */
    private final Map<String, Long> failed = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > MOST_FAILED;
        }
    });
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();

    @Autowired
    ClientPages(ObjectMapper json) {
        this(json, WHOLE);
    }

    ClientPages(ObjectMapper json, Duration patience) {
        this.json = json;
        this.patience = patience;
    }

    /** 正在读的太多了，过一会儿再来。 */
    static class Busy extends RuntimeException {
        Busy() {
            super("Too many client pages at once", null, false, false);
        }
    }

    record Page(String name, List<String> redirects, Duration fresh) {}

    static boolean isAddress(String id) {
        return id.startsWith("https://");
    }

    /** 读不到、写得不对，都返回 null。 */
    Page read(String id) {
        Long until = failed.get(id);
        if (!proper(id) || until != null && until > System.currentTimeMillis())
            return null;
        if (!room.tryAcquire())
            throw new Busy();
        FutureTask<Page> work = new FutureTask<>(() -> fetch(id));
        // 真的停下来了才让出位置
        Thread.startVirtualThread(() -> {
            try {
                work.run();
            } finally {
                room.release();
            }
        });
        Page page = null;
        try {
            page = work.get(patience.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            work.cancel(true);
            log.info("程序的说明 {} 太慢，不等了", id);
        } catch (ExecutionException e) {
            log.info("程序的说明 {} 读不到：{}", id, e.getCause().toString());
        } catch (InterruptedException e) {
            work.cancel(true);
            Thread.currentThread().interrupt();
            return null;
        }
        if (page == null)
            failed.put(id, System.currentTimeMillis() + FORGET.toMillis());
        else
            failed.remove(id);
        return page;
    }

    Page fetch(String id) throws IOException, InterruptedException {
        URI uri = URI.create(id);
        if (!outside(uri.getHost()))
            return null;
        HttpResponse<InputStream> answer = http.send(HttpRequest.newBuilder(uri).timeout(patience).header("Accept", "application/json").build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = answer.body()) {
            byte[] bytes = answer.statusCode() == 200 ? body.readNBytes(MAX_BYTES + 1) : new byte[0];
            return bytes.length == 0 || bytes.length > MAX_BYTES ? null
                    : parse(id, json.readTree(bytes), answer.headers().firstValue("cache-control").orElse(""));
        }
    }

    private static boolean proper(String id) {
        try {
            return proper(URI.create(id), id);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static boolean proper(URI uri, String id) {
        String path = uri.getRawPath();
        return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null && uri.getRawFragment() == null
                && (uri.getPort() == -1 || uri.getPort() == 443) && path != null && path.length() > 1 && uri.normalize().toString().equals(id);
    }

    /** 每一个地址都要是外面的。中途换掉地址也没用：里面的机器拿不出那个网站的证书。 */
    static boolean outside(String host) throws UnknownHostException {
        for (InetAddress address : InetAddress.getAllByName(host))
            if (!outside(address))
                return false;
        return true;
    }

    static boolean outside(InetAddress address) {
        byte[] b = address.getAddress();
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress())
            return false;
        int first = b[0] & 0xff, second = b[1] & 0xff;
        if (b.length == 4)
            return first != 0 && first < 240 && !(first == 100 && second >= 64 && second < 128) && !(first == 192 && second == 0 && b[2] == 0) && !(first == 198 && (second == 18 || second == 19));
        // 只有 2000::/3 是外面的；里面还有几段能绕回 IPv4
        return (first & 0xe0) == 0x20 && !(first == 0x20 && second == 0x02) && !(first == 0x20 && second == 0x01 && b[2] == 0 && b[3] == 0);
    }

    static Page parse(String id, JsonNode page, String cacheControl) {
        if (page == null || !page.path("client_id").asText("").equals(id) || !page.path("redirect_uris").isArray())
            return null;
        String method = page.path("token_endpoint_auth_method").asText("none");
        if (!method.equals("none") && !method.equals("private_key_jwt"))
            return null;
        List<String> redirects = new ArrayList<>();
        // 不收的那几个跳过，剩下的照用
        page.path("redirect_uris").forEach(uri -> { if (redirects.size() < 20 && ReturnAddress.allowed(uri.asText())) redirects.add(uri.asText()); });
        return redirects.isEmpty() ? null : new Page(page.path("client_name").asText(""), redirects, fresh(cacheControl));
    }

    static Duration fresh(String cacheControl) {
        Matcher found = MAX_AGE.matcher(cacheControl.toLowerCase());
        if (cacheControl.contains("no-store") || cacheControl.contains("no-cache"))
            return SHORTEST;
        Duration told = found.find() ? Duration.ofSeconds(Long.parseLong(found.group(1))) : USUAL;
        return told.compareTo(SHORTEST) < 0 ? SHORTEST : told.compareTo(LONGEST) > 0 ? LONGEST : told;
    }
}
