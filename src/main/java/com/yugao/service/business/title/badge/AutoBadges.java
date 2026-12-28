package com.yugao.service.business.title.badge;

import com.yugao.converter.TitleConverter;
import com.yugao.domain.title.Title;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.title.BadgeMapper;
import com.yugao.mapper.title.UserTitleMapper;
import com.yugao.service.data.title.TitleService;
import com.yugao.service.data.title.UserTitleService;
import com.yugao.service.handler.EventHandler;
import com.yugao.vo.title.TitleVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 做到了就自动给的徽章。给了就不再收回，后来断签、删帖都不影响。 */
@Slf4j
@Component
public class AutoBadges {

    private static final int BATCH = 500;

    private final Map<TitleConditionTypeEnum, BadgeCounter> counters;
    private final TitleService titleService;
    private final UserTitleService userTitleService;
    private final UserTitleMapper userTitleMapper;
    private final BadgeMapper badgeMapper;
    private final EventHandler eventHandler;

    public AutoBadges(List<BadgeCounter> counters, TitleService titleService, UserTitleService userTitleService,
                      UserTitleMapper userTitleMapper, BadgeMapper badgeMapper, EventHandler eventHandler) {
        this.counters = counters.stream().collect(Collectors.toMap(BadgeCounter::type, Function.identity()));
        this.titleService = titleService;
        this.userTitleService = userTitleService;
        this.userTitleMapper = userTitleMapper;
        this.badgeMapper = badgeMapper;
        this.eventHandler = eventHandler;
    }

    public boolean handles(TitleConditionTypeEnum type) {
        return counters.containsKey(type);
    }

    /** 数目刚变多时调用，够了就给。出错只记日志，不能让签到、发帖跟着失败。 */
    public void check(Long userId, TitleConditionTypeEnum type) {
        try {
            Set<Long> owned = new HashSet<>(userTitleService.getTitleIdsByUserId(userId));
            List<Title> left = titleService.getTitlesByCondition(type).stream().filter(title -> !owned.contains(title.getId())).toList();
            if (left.isEmpty())
                return;
            int count = counters.get(type).count(userId);
            Title best = null;
            // 从低到高。一次够了好几个时都给，只通知最高的那个
            for (Title title : left)
                if (title.getConditionValue() <= count && userTitleMapper.grant(userId, title.getId(), LocalDateTime.now()) > 0)
                    best = title;
            if (best == null)
                return;
            Long level = titleService.getAllExpTitles().stream().map(Title::getId).filter(owned::contains).reduce((lower, higher) -> higher).orElse(null);
            userTitleMapper.wearIfFollowing(userId, level, best.getId());
            eventHandler.notifyNewTitle(userId, best.getId());
        } catch (RuntimeException e) {
            log.error("Failed to give {} badges to user {}", type, userId, e);
        }
    }

    /** 新建了一个，或者改了要求：已经做到的人马上得到。人可能很多，不逐个通知 */
    public void giveToQualified(Title title) {
        List<Long> people = counters.get(title.getConditionType()).reached(title.getConditionValue());
        for (int from = 0; from < people.size(); from += BATCH)
            badgeMapper.grantAll(title.getId(), people.subList(from, Math.min(from + BATCH, people.size())), LocalDateTime.now());
    }

    /** 还没得到的，要做到多少、现在做到多少。 */
    public record Goal(TitleVO title, int now) {}

    public List<Goal> goals(Long userId) {
        Set<Long> owned = new HashSet<>(userTitleService.getTitleIdsByUserId(userId));
        List<Goal> goals = new ArrayList<>();
        counters.forEach((type, counter) -> {
            List<Title> left = titleService.getTitlesByCondition(type).stream().filter(title -> !owned.contains(title.getId())).toList();
            if (left.isEmpty())
                return;
            int now = counter.count(userId);
            left.forEach(title -> goals.add(new Goal(TitleConverter.toTitleVO(title), now)));
        });
        // 快要得到的在前
        goals.sort(Comparator.comparingDouble(goal -> -(double) goal.now() / Math.max(1, goal.title().getConditionValue())));
        return goals;
    }
}
