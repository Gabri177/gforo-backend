package com.yugao.service.business.year;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.converter.UserConverter;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.year.YearMapper;
import com.yugao.mapper.year.YearMapper.Slot;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.handler.UserHandler;
import com.yugao.vo.user.SimpleUserVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 年度报告，只给自己看。要看时现算，几条汇总的查询就够；每人每天算一次，当天再看用存下来的。
 * 匿名板块里写的只算进总数，是哪个帖子、哪个板块、和谁说话都不提，所以做成图片发出去也不会露出来。
 */
@Slf4j
@Service
public class YearReports {

    /** 图片和链接、网址、空白和排版符号 */
    private static final String NOT_WORDS = "!?\\[[^\\]]*\\]\\([^)]*\\)|https?://[^[:space:]]+|[[:space:]#*>`_~|-]";
    private static final int BADGES = 12;
    private static final int SLOT_SECONDS = 1800;

    public record Board(Long id, String name, int times) {}

    public record Best(Long id, String title, int likes, int replies) {}

    public record First(Long id, String title, Date createTime) {}

    public record Person(SimpleUserVO user, int times) {}

    /** @param hours 一天 24 个小时各说了多少次话；days 是一共有几天说过话；badgeCount 可能比 badges 里的多 */
    public record Report(int year, int posts, int replies, long chars, int likes, int days, List<Integer> hours, Board board, Best best, First first,
                         int streak, Person person, List<YearMapper.Badge> badges, int badgeCount) {}

    private final YearMapper mapper;
    private final LikeService likes;
    private final UserHandler users;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Clock clock;

    @Autowired
    public YearReports(YearMapper mapper, LikeService likes, UserHandler users, StringRedisTemplate redis, ObjectMapper json, @Value("${gforo.time-zone}") ZoneId zone) {
        this(mapper, likes, users, redis, json, Clock.system(zone));
    }

    YearReports(YearMapper mapper, LikeService likes, UserHandler users, StringRedisTemplate redis, ObjectMapper json, Clock clock) {
        this.mapper = mapper;
        this.likes = likes;
        this.users = users;
        this.redis = redis;
        this.json = json;
        this.clock = clock;
    }

    /** 哪几年说过话、说了多少次，近的在前。首页也要问，所以存一个小时。 */
    public List<YearMapper.Count> years(Long me) {
        return cached("years:" + me, Duration.ofHours(1), new TypeReference<>() {},
                () -> mapper.years(me, ZonedDateTime.now(clock).getOffset().getId().replace("Z", "+00:00")), found -> true);
    }

    public Report report(Long me, int year) {
        if (year < 2000 || year > Year.now(clock).getValue())
            throw new BusinessException(ResultCodeEnum.YEAR_NOT_FOUND);
        return cached("year:" + me + ":" + year + ":" + LocalDate.now(clock), Duration.ofDays(1), new TypeReference<>() {},
                () -> count(me, year), found -> found.posts() + found.replies() > 0);
    }

    private Report count(Long me, int year) {
        ZoneId zone = clock.getZone();
        long from = LocalDate.of(year, 1, 1).atStartOfDay(zone).toEpochSecond(), to = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toEpochSecond();
        List<Slot> slots = mapper.slots(me, from, to, NOT_WORDS);
        int posts = 0, replies = 0;
        long chars = 0;
        Integer[] hours = new Integer[24];
        Arrays.fill(hours, 0);
        Set<LocalDate> days = new HashSet<>();
        for (Slot slot : slots) {
            ZonedDateTime when = Instant.ofEpochSecond(slot.slot() * SLOT_SECONDS).atZone(zone);
            hours[when.getHour()] += slot.times();
            days.add(when.toLocalDate());
            chars += slot.chars();
            if ("POST".equals(slot.kind())) posts += slot.times();
            else replies += slot.times();
        }
        if (slots.isEmpty())
            return new Report(year, 0, 0, 0, 0, 0, List.of(hours), null, null, null, 0, null, List.of(), 0);

        List<YearMapper.Post> mine = mapper.posts(me, from, to);
        YearMapper.BoardCount board = mapper.board(me, from, to);
        YearMapper.Talk talk = mapper.talk(me, from, to);
        List<YearMapper.Badge> badges = mapper.badges(me, from, to);
        // 等级是一级一级涨上来的，只留最高的那个
        long levels = badges.stream().filter(badge -> "exp".equals(badge.conditionType())).count();
        List<YearMapper.Badge> shown = badges.stream().limit(badges.size() - Math.max(0, levels - 1)).toList();
        return new Report(year, posts, replies, chars, Math.max(0, mapper.likes(me, from, to)), days.size(), List.of(hours),
                board == null ? null : new Board(board.id(), board.name(), board.times()),
                best(mine), mine.isEmpty() ? null : new First(mine.get(0).id(), mine.get(0).title(), mine.get(0).createTime()),
                longest(mapper.checkIns(me, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))),
                talk == null ? null : new Person(UserConverter.toSimpleVO(users.getUser(talk.userId())), talk.times()),
                shown.stream().limit(BADGES).toList(), shown.size());
    }

    /** 赞最多的，一样多时看回复。没有人理的不算。 */
    private Best best(List<YearMapper.Post> posts) {
        Map<Long, Integer> liked = likes.countLikePosts(posts.stream().map(YearMapper.Post::id).toList());
        return posts.stream().map(post -> new Best(post.id(), post.title(), Math.max(0, liked.getOrDefault(post.id(), 0)), post.replies()))
                .filter(post -> post.likes() + post.replies() > 0)
                .max(Comparator.comparingInt(Best::likes).thenComparingInt(Best::replies)).orElse(null);
    }

    /** 最长连着几天。days 从早到晚，每天一个。 */
    static int longest(List<LocalDate> days) {
        int longest = 0, run = 0;
        LocalDate last = null;
        for (LocalDate day : days) {
            run = last != null && last.plusDays(1).equals(day) ? run + 1 : 1;
            longest = Math.max(longest, run);
            last = day;
        }
        return longest;
    }

    /** 存不了、读不出来时，就现算。 */
    private <T> T cached(String key, Duration keep, TypeReference<T> type, Supplier<T> count, Predicate<T> worth) {
        try {
            String saved = redis.opsForValue().get(key);
            if (saved != null)
                return json.readValue(saved, type);
        } catch (Exception e) {
            log.warn("Could not read {}: {}", key, e.getMessage());
        }
        T found = count.get();
        if (worth.test(found)) {
            try {
                redis.opsForValue().set(key, json.writeValueAsString(found), keep);
            } catch (Exception e) {
                log.warn("Could not save {}: {}", key, e.getMessage());
            }
        }
        return found;
    }
}
