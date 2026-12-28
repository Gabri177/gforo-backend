package com.yugao.service.business.town;

import com.yugao.domain.user.User;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.town.CanvasMapper;
import com.yugao.mapper.town.CanvasMapper.Canvas;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.PixelStream;
import com.yugao.vo.town.CanvasVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行。真的数据库里很多人同时画，另外用脚本试。 */
class CanvasServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int SIZE = CanvasService.SIDE * CanvasService.SIDE;

    private final CanvasMapper table = mock(CanvasMapper.class);
    private final MuteService mutes = mock(MuteService.class);
    private final UserService users = mock(UserService.class);
    private final PixelStream stream = mock(PixelStream.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final CanvasService canvas = new CanvasService(table, mutes, users, stream, new TransactionTemplate(transactions), ZONE);
    private final byte[] pixels = new byte[SIZE];

    @BeforeEach
    void anOpenCanvas() {
        when(table.of(YearMonth.now(ZONE).toString())).thenReturn(new Canvas(3L, YearMonth.now(ZONE).toString(), pixels, 5, 5));
        when(table.take(anyLong(), anyInt())).thenReturn(1);
        when(table.version(3L)).thenReturn(6L);
    }

    private static void refused(ResultCodeEnum code, Runnable action) {
        assertEquals(code, assertThrows(BusinessException.class, action::run).getResultCode());
    }

    @Test
    void everyoneWatchingIsTold() {
        assertEquals(CanvasService.WAIT_SECONDS, canvas.paint(8L, 127, 2, 15));
        verify(table).sign(eq(3L), eq(2 * 128 + 127), eq(8L), any());
        verify(table).put(3L, 2 * 128 + 127, 15);
        verify(stream).painted(3, 6, 127, 2, 15);
    }

    @Test
    void tooSoonChangesNothingAndSaysHowLong() {
        when(table.take(8L, CanvasService.WAIT_SECONDS)).thenReturn(0);
        when(table.left(8L, CanvasService.WAIT_SECONDS)).thenReturn(41L);
        BusinessException error = assertThrows(BusinessException.class, () -> canvas.paint(8L, 1, 1, 1));
        assertEquals(ResultCodeEnum.CANVAS_WAIT, error.getResultCode());
        assertEquals(Map.of("seconds", 41), error.getData());
        verify(table, never()).put(any(), anyInt(), anyInt());
        verify(table, never()).sign(any(), anyInt(), any(), any());
        verify(transactions).rollback(any());
        verifyNoInteractions(stream);
    }

    /** 一个人同时点很多下，只落一笔；别人的一笔都不丢 */
    @Test
    void manyHandsAtOnce() throws Exception {
        int people = 40, tapsEach = 5;
        Set<Long> took = ConcurrentHashMap.newKeySet();
        AtomicLong version = new AtomicLong();
        when(table.take(anyLong(), anyInt())).thenAnswer(call -> took.add(call.getArgument(0)) ? 1 : 0);
        when(table.left(anyLong(), anyInt())).thenReturn(60L);
        when(table.version(3L)).thenAnswer(call -> version.incrementAndGet());
        AtomicInteger waited = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(16);
        List<Callable<Void>> taps = new ArrayList<>();
        for (long person = 1; person <= people; person++) {
            long who = person;
            for (int tap = 0; tap < tapsEach; tap++)
                taps.add(() -> {
                    try {
                        canvas.paint(who, (int) who, 9, 4);
                    } catch (BusinessException e) {
                        waited.incrementAndGet();
                    }
                    return null;
                });
        }
        for (Future<Void> done : pool.invokeAll(taps))
            done.get();
        pool.shutdown();
        assertEquals(people * (tapsEach - 1), waited.get());
        verify(table, times(people)).put(eq(3L), anyInt(), eq(4));
        ArgumentCaptor<Integer> columns = ArgumentCaptor.forClass(Integer.class);
        verify(stream, times(people)).painted(eq(3L), anyLong(), columns.capture(), eq(9), eq(4));
        assertEquals(people, new HashSet<>(columns.getAllValues()).size());
    }

    /** 数据库为了解开互相等锁，会取消其中一笔，要自己再来一次 */
    @Test
    void aCancelledStrokeIsPaintedAgain() {
        when(table.put(3L, 0, 1)).thenThrow(new CannotAcquireLockException("deadlock")).thenReturn(1);
        canvas.paint(8L, 0, 0, 1);
        verify(table, times(2)).put(3L, 0, 1);
        verify(stream, times(1)).painted(3, 6, 0, 0, 1);
    }

    @Test
    void outsideOrMuted() {
        refused(ResultCodeEnum.CANVAS_OUTSIDE, () -> canvas.paint(8L, 128, 0, 1));
        refused(ResultCodeEnum.CANVAS_OUTSIDE, () -> canvas.paint(8L, 0, -1, 1));
        refused(ResultCodeEnum.CANVAS_OUTSIDE, () -> canvas.paint(8L, 0, 0, 16));
        refused(ResultCodeEnum.CANVAS_OUTSIDE, () -> canvas.wipe(120, 0, 9, 1));
        refused(ResultCodeEnum.CANVAS_OUTSIDE, () -> canvas.wipe(0, 0, 0, 1));
        doThrow(new BusinessException(ResultCodeEnum.USER_MUTED)).when(mutes).check(9L);
        refused(ResultCodeEnum.USER_MUTED, () -> canvas.paint(9L, 0, 0, 1));
        verify(table, never()).take(any(), anyInt());
    }

    @Test
    void twoPixelsShareAByte() {
        pixels[0] = 1;
        pixels[1] = 15;
        pixels[SIZE - 1] = 9;
        byte[] packed = Base64.getDecoder().decode(canvas.now().pixels());
        assertEquals(SIZE / 2, packed.length);
        assertEquals((byte) 0x1F, packed[0]);
        assertEquals((byte) 0x09, packed[packed.length - 1]);
    }

    /** 新的一个月第一个来的人铺开新的，画完的那张还在 */
    @Test
    void aNewMonthStartsBlank() {
        String month = YearMonth.now(ZONE).toString();
        when(table.of(month)).thenReturn(null, new Canvas(4L, month, new byte[SIZE], 0, 0));
        when(table.finished(eq(month), anyInt())).thenReturn(List.of(new CanvasMapper.Picture("2026-11", 812)));
        CanvasVO now = canvas.now();
        verify(table).open(month, SIZE);
        assertEquals(List.of(4L, 0L, 1), List.of(now.id(), now.version(), now.finished().size()));
        refused(ResultCodeEnum.CANVAS_NOT_FOUND, () -> canvas.of("1999-01"));
    }

    @Test
    void wipingLeavesTheRestAlone() {
        Arrays.fill(pixels, (byte) 7);
        when(table.painters(any(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt())).thenReturn(List.of(8L));
        User painter = new User();
        painter.setId(8L);
        painter.setUsername("someone");
        when(users.getUsersByIds(List.of(8L))).thenReturn(List.of(painter));
        when(table.hold(3L)).thenReturn(new Canvas(3L, "", pixels.clone(), 5, 5));
        canvas.wipe(126, 1, 2, 2);
        ArgumentCaptor<byte[]> after = ArgumentCaptor.forClass(byte[].class);
        verify(table).replace(eq(3L), after.capture());
        int blank = 0;
        for (byte colour : after.getValue())
            blank += colour == 0 ? 1 : 0;
        assertEquals(4, blank);
        assertEquals(0, after.getValue()[128 + 126]);
        assertEquals(7, after.getValue()[128 + 125]);
        verify(stream).wiped(3, 6, 126, 1, 2, 2);
    }
}
