package com.yugao.service.business.summary;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.summary.PostSummaryMapper;
import com.yugao.mapper.summary.PostSummaryMapper.*;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.limiter.Limits;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/** 帖子的省流总结：有人点了才写，写好以后大家看的都是同一份。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostSummaries {

    /** 回复到这么多条，或者主楼有这么长，才值得总结 */
    static final int ENOUGH_REPLIES = 10, ENOUGH_LETTERS = 1500;
    /** 又多了这么多条回复，才能重新写 */
    static final int NEW_REPLIES = 10;
    private static final int FLOORS = 400, ANSWERS = 1500, POINTS = 5;
    /** 比最慢的一次还长一点。后端中途停掉，过了这么久别人就能再点 */
    private static final Duration LOCK = Summarizer.TIMEOUT.multipliedBy(Summarizer.RETRIES + 1).plusSeconds(30);

    private final PostSummaryMapper mapper;
    private final AiSettings settings;
    private final Summarizer summarizer;
    private final DiscussPostService posts;
    private final Limits limits;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public record Place(Long id, Integer number) {}

    /** 一个要点，出自哪几楼。没有就是主楼。 */
    public record Point(String text, List<Place> floors) {}

    public record Summary(String gist, List<Point> points, int seen, int total, Date createTime) {}

    /** summary 是空的，就是还没写过。newer 是写完以后又多了几条；ready 是现在点了会不会去写；busy 是正在写。 */
    public record View(Summary summary, long newer, boolean ready, boolean busy) {}

    private static String lock(Long postId) {
        return "summary:writing:" + postId;
    }

    /** 没打开，或者帖子太短，返回 null，页面上什么都不显示。 */
    public View see(Long postId) {
        if (settings.keys() == null)
            return null;
        View view = look(post(postId));
        return view.summary() == null && !view.ready() ? null : view;
    }

    private DiscussPost post(Long postId) {
        DiscussPost post = posts.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        return post;
    }

    private View look(DiscussPost post) {
        Row row = mapper.find(post.getId());
        Size size = mapper.size(post.getId());
        // 读过的回复里有被删掉的，这份就不能再给人看；层数也会对不上
        if (row != null && mapper.countUpTo(post.getId(), row.lastComment()) != row.total())
            row = null;
        long newer = row == null ? 0 : size.total() - row.total();
        boolean ready = row == null ? size.total() >= ENOUGH_REPLIES || post.getContent().length() >= ENOUGH_LETTERS
                : newer >= NEW_REPLIES || !row.source().equals(source(post));
        return new View(row == null ? null : new Summary(row.gist(), points(row.points()), row.seen(), row.total(), row.createTime()),
                newer, ready, Boolean.TRUE.equals(redis.hasKey(lock(post.getId()))));
    }

    private static String source(DiscussPost post) {
        return DigestUtils.md5DigestAsHex((post.getTitle() + "\n" + post.getContent()).getBytes(StandardCharsets.UTF_8));
    }

    private List<Point> points(String saved) {
        try {
            return json.readValue(saved, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    /** 写一份。没有新东西就直接给原来的；同一个帖子一次只有一个人在写。 */
    public View write(Long postId, Long userId) {
        AiSettings.Keys keys = settings.keys();
        if (keys == null)
            throw new BusinessException(ResultCodeEnum.AI_OFF);
        View before = look(post(postId));
        if (!before.ready()) {
            if (before.summary() == null)
                throw new BusinessException(ResultCodeEnum.SUMMARY_TOO_SHORT);
            return before;
        }
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock(postId), userId.toString(), LOCK)))
            throw new BusinessException(ResultCodeEnum.SUMMARY_BUSY);
        try {
            limits.summary(userId, settings.dayMax());
            write(post(postId), userId, keys);
        } finally {
            redis.delete(lock(postId));
        }
        return look(post(postId));
    }

    private void write(DiscussPost post, Long userId, AiSettings.Keys keys) {
        Size size = mapper.size(post.getId());
        List<Floor> floors = mapper.hottest(post.getId(), ThreadText.ONE_FLOOR + 1, FLOORS);
        List<PostSummaryMapper.Answer> answers = floors.isEmpty() ? List.of()
                : mapper.answers(floors.stream().map(Floor::id).toList(), ThreadText.ONE_ANSWER + 1, ANSWERS);
        ThreadText thread = ThreadText.of(post, floors, answers);
        Summarizer.Answer answer;
        try {
            answer = summarizer.read(keys, thread.text());
        } catch (Summarizer.Failed e) {
            log.warn("帖子 {} 没总结成: {}", post.getId(), e.getMessage());
            settings.failed(e.getMessage());
            throw new BusinessException(ResultCodeEnum.SUMMARY_FAILED);
        }
        String gist = tidy(answer.gist, 600);
        List<Point> points = answer.points == null ? List.of() : answer.points.stream()
                .filter(point -> point != null && !tidy(point.text, 400).isEmpty()).limit(POINTS)
                .map(point -> new Point(tidy(point.text, 400), places(point.floors, thread.floors()))).toList();
        if (gist.isEmpty() || points.isEmpty()) {
            settings.failed("empty answer");
            throw new BusinessException(ResultCodeEnum.SUMMARY_FAILED);
        }
        try {
            mapper.save(new Row(post.getId(), gist, json.writeValueAsString(points), Math.min(thread.seen(), size.total().intValue()),
                    size.total().intValue(), size.lastComment(), source(post), keys.model(), userId, null));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        settings.worked();
    }

    /** 只留真的读过的楼层，AI 编出来的不要。 */
    private static List<Place> places(List<Integer> numbers, Map<Integer, Long> known) {
        return numbers == null ? List.of() : numbers.stream().filter(known::containsKey).distinct().sorted().limit(3)
                .map(number -> new Place(known.get(number), number)).toList();
    }

    private static String tidy(String text, int max) {
        String one = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        return one.length() <= max ? one : one.substring(0, max - 1) + "…";
    }
}
