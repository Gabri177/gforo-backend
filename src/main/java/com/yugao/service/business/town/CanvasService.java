package com.yugao.service.business.town;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.town.CanvasMapper;
import com.yugao.mapper.town.CanvasMapper.Canvas;
import com.yugao.mapper.town.CanvasMapper.Mark;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.PixelStream;
import com.yugao.converter.UserConverter;
import com.yugao.domain.user.User;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.vo.town.CanvasVO;
import com.yugao.vo.town.PixelVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 大家一起画的像素画布：每人隔一会儿能落一笔。每个月一张，到了下个月自然是新的，画完的留着。
 * 落笔的顺序固定是：自己的冷却 → 这个点是谁画的 → 画布。所有人抢的只有最后一步，而且只有一句 UPDATE。
 */
@Service
public class CanvasService {

    public static final int SIDE = 128, COLOURS = 16, WAIT_SECONDS = 60;
    private static final int FINISHED_SHOWN = 12, NAMES_IN_LOG = 5;

    private final CanvasMapper mapper;
    private final MuteService mutes;
    private final UserService users;
    private final PixelStream stream;
    private final TransactionTemplate transaction;
    private final ZoneId zone;

    public CanvasService(CanvasMapper mapper, MuteService mutes, UserService users, PixelStream stream, TransactionTemplate transaction, @Value("${gforo.time-zone}") ZoneId zone) {
        this.mapper = mapper;
        this.mutes = mutes;
        this.users = users;
        this.stream = stream;
        this.transaction = transaction;
        this.zone = zone;
    }

    public CanvasVO now() {
        Canvas canvas = current();
        return show(canvas, mapper.finished(canvas.season(), FINISHED_SHOWN));
    }

    /** 某个月的画。season 像 2026-12 */
    public CanvasVO of(String season) {
        Canvas canvas = mapper.of(season);
        if (canvas == null)
            throw new BusinessException(ResultCodeEnum.CANVAS_NOT_FOUND);
        return show(canvas, List.of());
    }

    /** 落一笔。画得太快时报错，并告诉对方还要等几秒。返回下一笔要等几秒。 */
    public int paint(Long userId, int x, int y, int colour) {
        if (!inside(x) || !inside(y) || colour < 0 || colour >= COLOURS)
            throw new BusinessException(ResultCodeEnum.CANVAS_OUTSIDE);
        mutes.check(userId);
        Long canvas = current().id();
        int spot = y * SIDE + x;
        Long version = DeadlockRetry.call(() -> transaction.execute(status -> {
            mapper.join(userId);
            if (mapper.take(userId, WAIT_SECONDS) == 0)
                throw new BusinessException(ResultCodeEnum.CANVAS_WAIT, Map.of("seconds", wait(userId)));
            mapper.sign(canvas, spot, userId, new Date());
            mapper.put(canvas, spot, colour);
            return mapper.version(canvas);
        }));
        stream.painted(canvas, version, x, y, colour);
        return WAIT_SECONDS;
    }

    /** 还要等几秒才能画，0 是现在就能画 */
    public int wait(Long userId) {
        Long left = mapper.left(userId, WAIT_SECONDS);
        return left == null ? 0 : (int) Math.max(0, left);
    }

    /** 没人画过是 null */
    public PixelVO at(int x, int y) {
        if (!inside(x) || !inside(y))
            throw new BusinessException(ResultCodeEnum.CANVAS_OUTSIDE);
        Mark mark = mapper.at(current().id(), y * SIDE + x);
        return mark == null ? null : new PixelVO(UserConverter.toSimpleVO(users.getUserById(mark.userId())), mark.createTime());
    }

    /** 管理员擦掉一块。擦完是没画过的样子。 */
    public void wipe(int x, int y, int width, int height) {
        if (!inside(x) || !inside(y) || width < 1 || height < 1 || x + width > SIDE || y + height > SIDE)
            throw new BusinessException(ResultCodeEnum.CANVAS_OUTSIDE);
        Long canvas = current().id();
        AdminNote.about("(" + x + ", " + y + ") " + width + "×" + height);
        AdminNote.add("painters", names(mapper.painters(canvas, SIDE, x, y, width, height, NAMES_IN_LOG)));
        Long version = DeadlockRetry.call(() -> transaction.execute(status -> {
            mapper.unsign(canvas, SIDE, x, y, width, height);
            byte[] pixels = mapper.hold(canvas).pixels();
            for (int row = y; row < y + height; row++)
                Arrays.fill(pixels, row * SIDE + x, row * SIDE + x + width, (byte) 0);
            mapper.replace(canvas, pixels);
            return mapper.version(canvas);
        }));
        stream.wiped(canvas, version, x, y, width, height);
    }

    private String names(List<Long> ids) {
        if (ids.isEmpty())
            return null;
        Map<Long, User> found = users.getUsersByIds(ids).stream().collect(Collectors.toMap(User::getId, user -> user));
        return ids.stream().map(found::get).filter(Objects::nonNull).map(User::getUsername).collect(Collectors.joining(", "));
    }

    /** 这个月的画布。月初第一个来的人把它铺开。 */
    private Canvas current() {
        String season = YearMonth.now(zone).toString();
        Canvas canvas = mapper.of(season);
        if (canvas == null) {
            mapper.open(season, SIDE * SIDE);
            canvas = mapper.of(season);
        }
        return canvas;
    }

    private static CanvasVO show(Canvas canvas, List<CanvasMapper.Picture> finished) {
        return new CanvasVO(canvas.id(), canvas.season(), canvas.version(), canvas.painted(), pack(canvas.pixels()), finished);
    }

    /** 16 种颜色只要 4 位，两个点合成一个字节 */
    static String pack(byte[] pixels) {
        byte[] packed = new byte[pixels.length / 2];
        for (int i = 0; i < packed.length; i++)
            packed[i] = (byte) (pixels[2 * i] << 4 | pixels[2 * i + 1] & 15);
        return Base64.getEncoder().encodeToString(packed);
    }

    private static boolean inside(int at) {
        return at >= 0 && at < SIDE;
    }
}
