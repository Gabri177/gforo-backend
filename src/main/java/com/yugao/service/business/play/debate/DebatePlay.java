package com.yugao.service.business.play.debate;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.play.PostDebate;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.DebateSideEnum;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.DebateMapper;
import com.yugao.mapper.play.DebateMapper.Line;
import com.yugao.mapper.play.DebateMapper.Speaker;
import com.yugao.mapper.play.DebateMapper.Stand;
import com.yugao.mapper.play.DebateMapper.Tally;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.play.PostPlay;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.validator.BoardGate;
import com.yugao.util.content.Snippet;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.vo.play.DebateVO;
import com.yugao.vo.play.DebateVO.Card;
import com.yugao.vo.play.DebateVO.Score;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 辩论擂台：楼主写下两边，大家选边站，说话的人旁边标着他站哪边。
 * 只选边没说话的人，任何地方都不说是谁选了什么；匿名板块里，说了话的人也只有代号。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DebatePlay implements PostPlay {

    static final int SIDE_LENGTH = 20;
    /** 0 是不设结束时间 */
    static final Set<Integer> DAYS = Set.of(0, 1, 3, 7);
    /** 哪两条最有力，算一次管这么久：要看完整个帖子的赞，不用每个人打开都算 */
    private static final int BEST_KEPT_SECONDS = 30;

    private final DebateMapper mapper;
    private final DiscussPostService posts;
    private final CommentService comments;
    private final UserService users;
    private final BoardService boards;
    private final BoardGate boardGate;
    private final LikeService likes;
    private final Anonymity anonymity;
    private final CommunityMapper community;
    private final ContentGuard contentGuard;
    private final RedisService redis;
    private final PlayNotifier notifier;

    @Override
    public PlayKindEnum kind() {
        return PlayKindEnum.DEBATE;
    }

    @Override
    public void check(JsonNode setting, Long userId) {
        String a = side(setting, "a"), b = side(setting, "b");
        if (isBad(a) || isBad(b) || a.equalsIgnoreCase(b))
            throw new BusinessException(ResultCodeEnum.DEBATE_SIDES);
        if (!setting.path("days").isIntegralNumber() || !DAYS.contains(setting.path("days").asInt()))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        contentGuard.words(a, b);
    }

    private static String side(JsonNode setting, String name) {
        return setting.path(name).asText("").replaceAll("[\\s\\p{Cc}\\p{Cf}]+", " ").trim();
    }

    private static boolean isBad(String side) {
        return side.isEmpty() || side.codePointCount(0, side.length()) > SIDE_LENGTH;
    }

    @Override
    public void create(DiscussPost post, JsonNode setting) {
        int days = setting.path("days").asInt();
        PostDebate debate = new PostDebate();
        debate.setPostId(post.getId());
        debate.setSideA(side(setting, "a"));
        debate.setSideB(side(setting, "b"));
        debate.setDeadline(days == 0 ? null : Date.from(Instant.now().plus(Duration.ofDays(days))));
        mapper.insert(debate);
    }

    @Override
    public DebateVO view(DiscussPost post, Long me) {
        PostDebate debate = mapper.selectById(post.getId());
        if (debate == null)
            return null;
        Score score = score(debate, post);
        Stand stand = me == null ? null : mapper.stand(post.getId(), me);
        Anonymity.Masks masks = anonymity.of(post);
        boolean hidden = masks.hides(post.getId());
        Map<String, DebateSideEnum> sides = new HashMap<>();
        boolean spoke = false;
        for (Speaker speaker : mapper.speakers(post.getId())) {
            spoke |= speaker.userId().equals(me);
            sides.put(hidden ? "a" + masks.alias(post.getId(), speaker.userId()).getAlias() : "u" + speaker.userId(), speaker.side());
        }
        return new DebateVO(debate.getSideA(), debate.getSideB(), score, debate.getDeadline(), stand == null ? null : stand.side(),
                !score.over() && stand != null && !Boolean.TRUE.equals(stand.switched()), spoke, sides, best(post, masks, me));
    }

    /** 页面开着时定时来问的，只有几个数。 */
    public Score score(Long postId) {
        DiscussPost post = posts.getDiscussPostById(postId);
        PostDebate debate = post == null ? null : mapper.selectById(postId);
        if (debate == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        return score(debate, post);
    }

    private Score score(PostDebate debate, DiscussPost post) {
        Map<DebateSideEnum, Tally> tally = tally(List.of(debate.getPostId())).getOrDefault(debate.getPostId(), Map.of());
        long switched = tally.values().stream().mapToLong(Tally::switched).sum();
        return new Score(votes(tally, DebateSideEnum.A), votes(tally, DebateSideEnum.B), switched,
                debate.isOver() || BoardGate.closed(boards.getBoardById(post.getBoardId())));
    }

    private Map<Long, Map<DebateSideEnum, Tally>> tally(Collection<Long> postIds) {
        return postIds.isEmpty() ? Map.of() : mapper.tally(postIds).stream()
                .collect(Collectors.groupingBy(Tally::postId, Collectors.toMap(Tally::side, Function.identity())));
    }

    private static long votes(Map<DebateSideEnum, Tally> tally, DebateSideEnum side) {
        return tally.containsKey(side) ? tally.get(side).votes() : 0;
    }

    /** 每边获赞最多的一条，至少要有一个赞。 */
    private Map<DebateSideEnum, DebateVO.Line> best(DiscussPost post, Anonymity.Masks masks, Long me) {
        Map<DebateSideEnum, DebateVO.Line> best = new EnumMap<>(DebateSideEnum.class);
        for (Long id : bestIds(post.getId())) {
            Comment comment = comments.findCommentById(id);
            if (comment == null || comment.getStatus() == StatusEnum.DELETED)
                continue;
            // 算好以后他可能换过边，站哪边要看现在的
            Stand stand = mapper.stand(post.getId(), comment.getUserId());
            boolean hidden = masks.hides(post.getId());
            if (stand == null || best.containsKey(stand.side()) || (!hidden && me != null && community.hasBlocked(me, comment.getUserId())))
                continue;
            User author = hidden ? null : users.getUserById(comment.getUserId());
            SimpleUserVO shown = hidden ? masks.alias(post.getId(), comment.getUserId()) : author == null ? null : UserConverter.toSimpleVO(author);
            best.put(stand.side(), new DebateVO.Line(id, shown, Snippet.of(comment.getContent()), likes.countLikeComments(List.of(id)).getOrDefault(id, 0)));
        }
        return best;
    }

    private List<Long> bestIds(Long postId) {
        String key = "debate:best:" + postId;
        String kept = redis.get(key);
        if (kept != null)
            return kept.isEmpty() ? List.of() : Arrays.stream(kept.split(",")).map(Long::valueOf).toList();
        List<Line> lines = mapper.lines(postId);
        Map<Long, Integer> counts = likes.countLikeComments(lines.stream().map(Line::id).toList());
        Map<DebateSideEnum, Long> best = new EnumMap<>(DebateSideEnum.class);
        for (Line line : lines) {
            int count = counts.getOrDefault(line.id(), 0);
            if (count > 0 && (!best.containsKey(line.side()) || count > counts.getOrDefault(best.get(line.side()), 0)))
                best.put(line.side(), line.id());
        }
        List<Long> ids = new ArrayList<>(best.values());
        redis.set(key, ids.stream().map(String::valueOf).collect(Collectors.joining(",")), BEST_KEPT_SECONDS, TimeUnit.SECONDS);
        return ids;
    }

    @Override
    public Map<Long, Card> cards(List<DiscussPost> posts) {
        List<Long> ids = posts.stream().map(DiscussPost::getId).toList();
        Map<Long, Map<DebateSideEnum, Tally>> tallies = tally(ids);
        return mapper.selectBatchIds(ids).stream().collect(Collectors.toMap(PostDebate::getPostId, debate -> {
            Map<DebateSideEnum, Tally> tally = tallies.getOrDefault(debate.getPostId(), Map.of());
            return new Card(debate.getSideA(), debate.getSideB(), votes(tally, DebateSideEnum.A), votes(tally, DebateSideEnum.B), debate.isOver());
        }));
    }

    /** 选边，或者换到另一边。换边只能换一次；再点一次自己站的那边，什么都不变。 */
    public DebateVO choose(Long postId, DebateSideEnum side, Long me) {
        DiscussPost post = posts.getDiscussPostById(postId);
        PostDebate debate = post == null ? null : mapper.selectById(postId);
        if (debate == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        boardGate.checkOpen(post.getBoardId());
        if (debate.isOver())
            throw new BusinessException(ResultCodeEnum.PLAY_OVER);
        DeadlockRetry.run(() -> {
            if (mapper.choose(postId, me, side) == 0 && mapper.change(postId, me, side) == 0 && mapper.stand(postId, me).side() != side)
                throw new BusinessException(ResultCodeEnum.DEBATE_SWITCHED);
        });
        return view(post, me);
    }

    /** 到时间的，把结果告诉楼主，和选了边又说过话的人。只投了票的人不打扰。 */
    void finishDue() {
        Date now = new Date();
        for (Long postId : mapper.due(now)) {
            try {
                if (mapper.finish(postId, now) > 0)
                    tellResult(postId);
            } catch (RuntimeException e) {
                log.error("The debate of post {} did not finish", postId, e);
            }
        }
    }

    private void tellResult(Long postId) {
        DiscussPost post = posts.getDiscussPostById(postId);
        if (post == null)
            return;
        PostDebate debate = mapper.selectById(postId);
        Map<DebateSideEnum, Tally> tally = tally(List.of(postId)).getOrDefault(postId, Map.of());
        Map<Long, DebateSideEnum> people = new HashMap<>();
        people.put(post.getUserId(), null);
        mapper.speakers(postId).forEach(speaker -> people.put(speaker.userId(), speaker.side()));
        people.forEach((user, side) -> {
            Map<String, Object> content = new HashMap<>();
            content.put("title", Objects.toString(post.getTitle(), ""));
            content.put("a", debate.getSideA());
            content.put("b", debate.getSideB());
            content.put("votesA", votes(tally, DebateSideEnum.A));
            content.put("votesB", votes(tally, DebateSideEnum.B));
            content.put("side", side);
            try {
                // 发送人写 0：匿名板块里，通知也不能带上楼主是谁
                notifier.send(0L, user, "DEBATE_OVER", content, postId, null);
            } catch (RuntimeException e) {
                log.error("Failed to tell {} how the debate of post {} ended", user, postId, e);
            }
        });
    }
}
