package com.yugao.service.business.connect;

import com.yugao.service.business.system.SiteSettings;
import com.yugao.service.limiter.VisitorAddress;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 网站自己的网址，写进给人打开的链接和给 agent 读的说明里，所以不能让来访的人左右。
 * 后台“网站”里填了就用填的。没填时，网站的服务器会在 X-Gforo-Site 里说自己是谁，只有一路上全是自己的机器才信；它没说，就用 frontend.url。
 */
@Component
@RequiredArgsConstructor
public class SiteAddress {

    public static final String HEADER = "X-Gforo-Site";

    private final VisitorAddress addresses;
    private final SiteSettings settings;

    /** 后面不带斜杠。 */
    public String of(HttpServletRequest request) {
        String set = settings.address();
        if (set != null)
            return set;
        String told = request.getHeader(HEADER);
        String origin = told != null && addresses.ours(request) ? SiteSettings.origin(told) : null;
        return origin == null ? settings.fileAddress() : origin;
    }

    /** 不在请求里的时候用，比如定时任务。 */
    public String own() {
        String set = settings.address();
        return set == null ? settings.fileAddress() : set;
    }
}
