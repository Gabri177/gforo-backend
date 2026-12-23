package com.yugao.service.limiter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class VisitorAddressTest {

    private final VisitorAddress address = new VisitorAddress(List.of());

    @Test
    void theVisitorIsFoundBehindOurOwnServers() {
        // 浏览器 → 网站前面的代理 → 网站 → nginx → 后端
        assertEquals("8.8.8.8", address.pick(List.of("8.8.8.8, 172.18.0.1"), "172.18.0.5"));
        assertEquals("8.8.8.8", address.pick(List.of("8.8.8.8", "10.0.0.2"), "127.0.0.1"));
        // 直接连后端，没有代理
        assertEquals("8.8.8.8", address.pick(List.of(), "8.8.8.8"));
    }

    @Test
    void madeUpAddressesAreIgnored() {
        assertEquals("8.8.8.8", address.pick(List.of("1.1.1.1, 8.8.8.8, 172.18.0.1"), "172.18.0.5"));
        assertEquals("8.8.8.8", address.pick(List.of("1.1.1.1"), "8.8.8.8"));
        assertEquals("8.8.8.8", address.pick(List.of("localhost, example.com, 8.8.8.8, 10.0.0.1"), "10.0.0.2"));
        assertEquals("10.0.0.2", address.pick(List.of("1.1.1.1, <script>"), "10.0.0.2"));
        assertEquals("10.0.0.9", address.pick(List.of("1.1.1.1,".repeat(5000) + "x, 10.0.0.9"), "10.0.0.2"));
    }

    @Test
    void peopleOnTheSameOfficeNetworkAreToldApart() {
        assertEquals("192.168.1.20", address.pick(List.of("192.168.1.20, 172.18.0.1"), "172.18.0.5"));
        assertNotEquals(address.pick(List.of("192.168.1.20"), "172.18.0.5"), address.pick(List.of("192.168.1.21"), "172.18.0.5"));
    }

    @Test
    void proxiesInTheSettingsAreSkipped() {
        VisitorAddress withCdn = new VisitorAddress(List.of(" 203.0.113.0/24 ", ""));
        assertEquals("8.8.8.8", withCdn.pick(List.of("8.8.8.8, 203.0.113.7"), "172.18.0.5"));
        assertEquals("203.0.113.7", address.pick(List.of("8.8.8.8, 203.0.113.7"), "172.18.0.5"));
    }

    @Test
    void oneHomeOnIpv6CountsOnce() {
        assertEquals(address.pick(List.of(), "2001:db8:1:2::1"), address.pick(List.of(), "2001:db8:1:2:ffff::9"));
        assertNotEquals(address.pick(List.of(), "2001:db8:1:2::1"), address.pick(List.of(), "2001:db8:1:3::1"));
        assertEquals("8.8.8.8", address.pick(List.of("::ffff:8.8.8.8"), "::1"));
        assertEquals("8.8.8.8", address.pick(List.of("8.8.8.8:51234, [::1]:80"), "fe80::1%eth0"));
    }
}
