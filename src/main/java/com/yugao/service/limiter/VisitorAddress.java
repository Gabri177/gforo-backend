package com.yugao.service.limiter;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 找出访客真正的网络地址。
 * 请求会经过网站服务器、nginx 这些自己的机器，每经过一台，就在 X-Forwarded-For 末尾记下上一家的地址。
 * 前面的部分谁都能随便写，所以从末尾往前找，跳过自己的机器，第一个外面的地址才算数。
 */
@Component
public class VisitorAddress {

    private static final Pattern LOOKS_LIKE_IP = Pattern.compile("[0-9a-fA-F:.]{2,45}");
    private static final int MAX_HOPS = 20;

    private final List<IpAddressMatcher> trusted;

    /** 内网地址都当成自己的机器。前面有 CDN，或者网站和后端不在同一个内网时，把它们的地址写进 gforo.trusted-proxies，用逗号隔开。 */
    public VisitorAddress(@Value("${gforo.trusted-proxies:}") List<String> trustedProxies) {
        this.trusted = trustedProxies.stream().map(String::trim).filter(text -> !text.isEmpty()).map(IpAddressMatcher::new).toList();
    }

    public String of(HttpServletRequest request) {
        return pick(Collections.list(request.getHeaders("X-Forwarded-For")), request.getRemoteAddr());
    }

    /** 是不是自己的机器直接发来的，比如网站的服务器。经过的每一台都要是自己的。 */
    public boolean ours(HttpServletRequest request) {
        List<String> hops = new ArrayList<>(List.of(String.join(",", Collections.list(request.getHeaders("X-Forwarded-For"))).split(",")));
        hops.add(request.getRemoteAddr());
        return hops.stream().map(String::trim).filter(hop -> !hop.isEmpty()).map(VisitorAddress::parse).allMatch(hop -> hop != null && isOurs(hop));
    }

    /** 不是普通请求的时候用，比如 WebSocket。forwarded 是所有的 X-Forwarded-For，peer 是直接连过来的那一家。 */
    public String pick(List<String> forwarded, String peer) {
        List<InetAddress> hops = new ArrayList<>();
        for (String part : String.join(",", forwarded).split(","))
            hops.add(parse(part.trim()));
        hops.add(parse(peer));
        if (hops.size() > MAX_HOPS)
            hops = hops.subList(hops.size() - MAX_HOPS, hops.size());

        InetAddress nearest = null;
        for (int i = hops.size() - 1; i >= 0; i--) {
            InetAddress hop = hops.get(i);
            // 认不出来的，说明从这里往前都是别人乱写的
            if (hop == null) break;
            nearest = hop;
            if (!isOurs(hop)) break;
        }
        return nearest == null ? "unknown" : group(nearest);
    }

    private boolean isOurs(InetAddress address) {
        byte[] bytes = address.getAddress();
        boolean uniqueLocal = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress() || uniqueLocal
                || trusted.stream().anyMatch(matcher -> matcher.matches(address.getHostAddress()));
    }

    /** 一户人家的 IPv6 有一大段地址可以换着用，前 64 位一样就算同一个。 */
    private static String group(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) return address.getHostAddress();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 8; i += 2) text.append(String.format("%02x%02x:", bytes[i], bytes[i + 1]));
        return text.append(":").toString();
    }

    private static InetAddress parse(String text) {
        if (text == null) return null;
        // 有的代理会带上端口：1.2.3.4:5678 或 [::1]:5678
        String host = text.startsWith("[") ? text.replaceFirst("^\\[([^]]*)].*$", "$1")
                : text.indexOf(':') == text.lastIndexOf(':') && text.contains(".") ? text.replaceFirst(":\\d+$", "") : text;
        int zone = host.indexOf('%');
        if (zone > 0) host = host.substring(0, zone);
        if (!LOOKS_LIKE_IP.matcher(host).matches() || !(host.contains(":") || host.matches("\\d{1,3}(\\.\\d{1,3}){3}"))) return null;
        try {
            return InetAddress.getByName(host);
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
