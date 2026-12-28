package com.yugao.service.business.watching;

import com.yugao.service.business.watching.Watching.Here;
import com.yugao.service.business.watching.Watching.Now;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 不依赖 Redis，只看怎么写、怎么加起来 */
class WatchingTest {

    private static final long NOW = 1_800_000_000_000L;

    @Test
    void addsUpEverySite() {
        Map<String, String> all = Map.of("s:aaaaaaaa", Watching.write(new Here(5, 1), NOW), "s:bbbbbbbb", Watching.write(new Here(2, 0), NOW), "reply", "42");
        assertEquals(new Now(7, 1, 42L, null), Watching.read(all, NOW + 1));
    }

    @Test
    void aSiteThatWentQuietStopsCountingWithinThirtySeconds() {
        Map<String, String> all = Map.of("s:aaaaaaaa", Watching.write(new Here(5, 1), NOW), "s:bbbbbbbb", Watching.write(new Here(2, 0), NOW + 20_000));
        assertEquals(7, Watching.read(all, NOW + 24_000).watching());
        assertEquals(new Now(2, 0, null, null), Watching.read(all, NOW + 25_000));
        assertEquals(new Now(0, 0, null, null), Watching.read(all, NOW + 60_000));
    }

    @Test
    void doesNotBelieveWildNumbers() {
        Now now = Watching.read(Map.of("s:aaaaaaaa", Watching.write(new Here(9_999_999, 9_999_999), NOW), "s:cccccccc", Watching.write(new Here(1, -4), NOW)), NOW);
        assertEquals(Watching.MOST + 1, now.watching());
        assertEquals(Watching.MOST, now.typing());
    }

    @Test
    void nobodyThere() {
        assertEquals(new Now(0, 0, null, null), Watching.read(Map.of(), NOW));
    }
}
