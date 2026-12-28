package com.yugao.service.business.connect;

import com.yugao.service.limiter.VisitorAddress;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;

/**
 * 网站自己的网址，写进给人打开的链接和给 agent 读的说明里，所以不能让来访的人左右。
 * 平时用 frontend.url。网站的服务器会在 X-Gforo-Site 里说自己是谁，只有一路上全是自己的机器才信，在本机和内网试的时候用得上。
 */
@Component
@RequiredArgsConstructor
public class SiteAddress {

    public static final String HEADER = "X-Gforo-Site";

    private final VisitorAddress addresses;

    @Value("${frontend.url:}")
    private String configured;

    /** 后面不带斜杠。 */
    public String of(HttpServletRequest request) {
        String told = request.getHeader(HEADER);
        String origin = told != null && addresses.ours(request) ? origin(told) : null;
        return origin == null ? own() : origin;
    }

    /** 不在请求里的时候用，比如定时任务。 */
    public String own() {
        String origin = origin(configured);
        return origin == null ? "http://localhost:3000" : origin;
    }

    static String origin(String url) {
        try {
            URI uri = URI.create(url.strip());
            if (uri.getHost() == null || uri.getRawUserInfo() != null || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())))
                return null;
            return uri.getScheme().toLowerCase() + "://" + uri.getHost().toLowerCase() + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
