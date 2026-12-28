package com.yugao.service.business.treasure;

import com.yugao.converter.UserConverter;
import com.yugao.domain.post.DiscussPost;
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
import com.yugao.vo.user.SimpleUserVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 寻宝砖：每天在最近热闹的帖子里藏几块金砖，先点到的归谁。
 * 藏在哪里哪儿都不列出来，只有登录的人打开那个帖子时才告诉他。
 */
@Slf4j
@Service
public class Treasures {

    /** 从最近有人说话的这么多个帖子里挑 */
    private static final int PLACES = 200;

    /** @param spot 露头的位置，0 到 9999，同一块一整天都在同一处 */
    public record Peek(int amount, int spot, boolean mine, SimpleUserVO finder) {}

    public record Found(int amount) {}

    public record Today(int hidden, int left) {}

    private final TreasureMapper mapper;
    private final BrickService brickService;
    private final CommunitySettings settings;
    private final DiscussPostService posts;
    private final UserHandler users;
    private final Watching watching;
    private final Clock clock;

    public Treasures(TreasureMapper mapper, BrickService brickService, CommunitySettings settings, DiscussPostService posts, UserHandler users, Watching watching,
                     @Value("${gforo.time-zone}") ZoneId zone) {
        this.mapper = mapper;
        this.brickService = brickService;
        this.settings = settings;
        this.posts = posts;
        this.users = users;
        this.watching = watching;
        this.clock = Clock.system(zone);
    }

    private LocalDate date() {
        return LocalDate.now(clock);
    }

    /** 这个帖子里有没有。没有、关掉了、或者自己今天已经挖到过别的，都是 null。 */
    public Peek peek(Long postId, Long me) {
        LocalDate day = date();
        Treasure here = mapper.in(day, postId);
        if (here == null || here.slot() >= settings.treasures())
            return null;
        boolean mine = me.equals(here.finderId());
        if (here.finderId() == null && mapper.hasFound(day, me))
            return null;
        return new Peek(here.amount(), Math.floorMod((day + "/" + postId).hashCode() * 31, 10_000), mine,
                here.finderId() == null || mine ? null : UserConverter.toSimpleVO(users.getUser(here.finderId())));
    }

    /** 今天藏了几块，还有几块没人挖到。只说几块，不说在哪里。 */
    public Today today() {
        int count = settings.treasures();
        return new Today(count, count == 0 ? 0 : mapper.left(date(), count));
    }

    /** 要包在 DeadlockRetry 里调用。同一个人再点一次，还是告诉他挖到了，砖只给一次。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Found claim(Long postId, Long me) {
        LocalDate day = date();
        Treasure here = mapper.in(day, postId);
        DiscussPost post = posts.getDiscussPostById(postId);
        if (here == null || post == null || here.slot() >= settings.treasures())
            throw new BusinessException(ResultCodeEnum.TREASURE_NONE);
        if (!me.equals(here.finderId())) {
            try {
                // 自己连点了几下，前一下已经拿到了，也算拿到
                if (mapper.take(day, postId, me) == 0 && !me.equals(mapper.in(day, postId).finderId()))
                    throw new BusinessException(ResultCodeEnum.TREASURE_GONE);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ResultCodeEnum.TREASURE_ONE_A_DAY);
            }
        }
        brickService.move(me, here.amount(), BrickReasonEnum.TREASURE, "treasure:" + day + ":" + here.slot(), postId, post.getTitle());
        watching.found(postId);
        return new Found(here.amount());
    }

    /** 每分钟看一眼今天的藏好了没有。几台后端一起跑也没关系，同一块只藏得进去一次。 */
    @Scheduled(initialDelayString = "PT15S", fixedDelayString = "PT1M")
    public void hide() {
        try {
            int count = settings.treasures();
            if (count == 0)
                return;
            LocalDate day = date();
            mapper.takeBack(day);
            List<Treasure> hidden = mapper.of(day);
            Set<Integer> slots = hidden.stream().map(Treasure::slot).collect(Collectors.toSet());
            if (slots.size() >= count && slots.contains(count - 1))
                return;
            Set<Long> used = hidden.stream().map(Treasure::postId).collect(Collectors.toSet());
            List<Long> places = new ArrayList<>(mapper.places(PLACES));
            places.removeAll(used);
            Collections.shuffle(places);
            int amount = settings.treasureBricks();
            for (int slot = 0; slot < count && !places.isEmpty(); slot++)
                if (!slots.contains(slot))
                    mapper.hide(day, slot, places.remove(places.size() - 1), amount);
        } catch (RuntimeException e) {
            log.error("Failed to hide today's golden bricks", e);
        }
    }
}
