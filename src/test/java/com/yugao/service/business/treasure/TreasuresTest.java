package com.yugao.service.business.treasure;

import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.BrickReasonEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.treasure.TreasureMapper;
import com.yugao.mapper.treasure.TreasureMapper.Treasure;
import com.yugao.service.business.brick.BrickService;
import com.yugao.service.business.community.CommunitySettings;
import com.yugao.service.business.watching.Watching;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.UserHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库：下面的表和数据库一样，“归谁”只能写一次，一个人一天也只能有一块 */
class TreasuresTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Shanghai"));

    private static class Table implements TreasureMapper {
        final Map<Integer, Treasure> rows = new ConcurrentHashMap<>();
        final List<Long> places = new ArrayList<>(LongStream.rangeClosed(1, 50).boxed().toList());

        public List<Treasure> of(LocalDate day) { return new ArrayList<>(rows.values()); }
        public Treasure in(LocalDate day, Long post) { return rows.values().stream().filter(row -> row.postId().equals(post)).findAny().orElse(null); }
        public boolean hasFound(LocalDate day, Long user) { return rows.values().stream().anyMatch(row -> user.equals(row.finderId())); }
        public int left(LocalDate day, int count) { return (int) rows.values().stream().filter(row -> row.finderId() == null && row.slot() < count).count(); }
        public List<Long> places(int limit) { return places; }
        public int takeBack(LocalDate day) { return rows.values().removeIf(row -> row.finderId() == null && !places.contains(row.postId())) ? 1 : 0; }
        public synchronized int hide(LocalDate day, int slot, Long post, int amount) {
            return in(day, post) == null && rows.putIfAbsent(slot, new Treasure(slot, post, amount, null)) == null ? 1 : 0;
        }
        public synchronized int take(LocalDate day, Long post, Long user) {
            Treasure row = in(day, post);
            if (row == null || row.finderId() != null) return 0;
            if (hasFound(day, user)) throw new DuplicateKeyException("uniq_finder");
            rows.put(row.slot(), new Treasure(row.slot(), post, row.amount(), user));
            return 1;
        }
    }

    private final Table table = new Table();
    private final BrickService bricks = mock(BrickService.class);
    private final CommunitySettings settings = mock(CommunitySettings.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final UserHandler users = mock(UserHandler.class);
    private final Treasures treasures = new Treasures(table, bricks, settings, posts, users, mock(Watching.class), ZoneId.of("Asia/Shanghai"));

    @BeforeEach
    void setUp() {
        when(settings.treasures()).thenReturn(3);
        when(settings.treasureBricks()).thenReturn(30);
        DiscussPost post = new DiscussPost();
        post.setTitle("标题");
        when(posts.getDiscussPostById(anyLong())).thenReturn(post);
        when(users.getUser(anyLong())).thenAnswer(call -> { User user = new User(); user.setId(call.getArgument(0)); return user; });
        treasures.hide();
    }

    private Long place(int slot) { return table.rows.get(slot).postId(); }

    private ResultCodeEnum refused(Long post, Long user) {
        return assertThrows(BusinessException.class, () -> treasures.claim(post, user)).getResultCode();
    }

    @Test
    void hidesThreeInDifferentPostsAndOnlyOnce() {
        assertEquals(3, table.rows.values().stream().map(Treasure::postId).distinct().count());
        Map<Integer, Treasure> before = Map.copyOf(table.rows);
        treasures.hide();
        assertEquals(before, table.rows);
        assertEquals(3, treasures.today().left());
    }

    @Test
    void aHundredPeopleTapAtOnceAndOneGetsIt() throws Exception {
        Long post = place(0);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<Future<Boolean>> tries = LongStream.rangeClosed(1, 100).mapToObj(user -> pool.submit(() -> {
            go.await();
            try {
                treasures.claim(post, user);
                return true;
            } catch (BusinessException e) {
                assertEquals(ResultCodeEnum.TREASURE_GONE, e.getResultCode());
                return false;
            }
        })).toList();
        go.countDown();
        int winners = 0;
        for (Future<Boolean> attempt : tries) if (attempt.get()) winners++;
        pool.shutdown();
        assertEquals(1, winners);
        verify(bricks, times(1)).move(anyLong(), eq(30), eq(BrickReasonEnum.TREASURE), eq("treasure:" + TODAY + ":0"), eq(post), eq("标题"));
        assertEquals(2, treasures.today().left());
    }

    @Test
    void onePersonGetsOneADayEvenWhenTappingTwoAtOnce() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<Future<Boolean>> tries = List.of(0, 1, 2).stream().map(slot -> pool.submit(() -> {
            try {
                treasures.claim(place(slot), 9L);
                return true;
            } catch (BusinessException e) {
                assertEquals(ResultCodeEnum.TREASURE_ONE_A_DAY, e.getResultCode());
                return false;
            }
        })).toList();
        int won = 0;
        for (Future<Boolean> attempt : tries) if (attempt.get()) won++;
        pool.shutdown();
        assertEquals(1, won);
        assertEquals(1, table.rows.values().stream().map(Treasure::finderId).filter(Objects::nonNull).count());
    }

    @Test
    void tellsOnlyWhatAPersonMaySee() {
        Long post = place(1), elsewhere = place(2);
        assertNull(treasures.peek(999L, 1L));
        assertEquals(ResultCodeEnum.TREASURE_NONE, refused(999L, 1L));
        Treasures.Peek first = treasures.peek(post, 1L);
        assertFalse(first.mine());
        assertNull(first.finder());
        assertEquals(first.spot(), treasures.peek(post, 2L).spot());

        treasures.claim(post, 1L);
        assertTrue(treasures.peek(post, 1L).mine());
        assertEquals(1L, treasures.peek(post, 2L).finder().getId());
        // 今天挖到过了，别处的不再露头
        assertNull(treasures.peek(elsewhere, 1L));
        assertNotNull(treasures.peek(elsewhere, 2L));
        assertEquals(ResultCodeEnum.TREASURE_GONE, refused(post, 2L));
        assertDoesNotThrow(() -> treasures.claim(post, 1L));
    }

    @Test
    void movesWhenThePostIsGoneAndStopsWhenSwitchedOff() {
        Long gone = place(0);
        table.places.remove(gone);
        treasures.hide();
        assertNotEquals(gone, place(0));
        assertEquals(3, table.rows.size());

        when(settings.treasures()).thenReturn(0);
        assertNull(treasures.peek(place(0), 1L));
        assertEquals(0, treasures.today().left());
        assertEquals(ResultCodeEnum.TREASURE_NONE, refused(place(0), 1L));
    }
}
