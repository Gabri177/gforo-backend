package com.yugao.service.business.play.prophecy;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.ProphecyMapper;
import com.yugao.mapper.play.ProphecyMapper.Count;
import com.yugao.mapper.play.ProphecyMapper.Prophecy;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.play.PlayGate;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.play.PostPlay;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.vo.play.ProphecyVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 预言帖：写下预测和揭晓的日子。那天之前大家说信不信，那天起三天里投票说中没说中，然后盖章。
 * 楼主自己不投。说中了，楼主得徽章，信过的人收到通知。
 */
@Component
@RequiredArgsConstructor
public class Prophecies implements PostPlay {

    static final String OPEN = "OPEN", CHECKING = "CHECKING", COUNTING = "COUNTING", SETTLED = "SETTLED";
    static final String RIGHT = "RIGHT", WRONG = "WRONG", UNSURE = "UNSURE";
    /** 投说中没说中有几天；少于这么多票不算数 */
    static final Duration VOTING = Duration.ofDays(3);
    private static final Duration AT_LEAST = Duration.ofDays(1);
    static final int ENOUGH = 3;
    private static final int LONGEST_DAYS = 366, STATEMENT_MAX = 200;

    private final ProphecyMapper mapper;
    private final PlayGate gate;
    private final PlayNotifier notifier;
    private final AutoBadges badges;
    private final ContentGuard guard;
    private final TransactionTemplate transaction;
    /** 测试里换成别的时间 */
    Clock clock = Clock.systemUTC();
    @Value("${gforo.time-zone}")
    ZoneId zone;

    @Override
    public PlayKindEnum kind() {
        return PlayKindEnum.PROPHECY;
    }

    /** 说中了会给楼主徽章，等于说出了是谁 */
    @Override
    public boolean anonymous() {
        return false;
    }

    @Override
    public void check(JsonNode setting, Long userId) {
        String statement = statement(setting);
        if (statement.length() > STATEMENT_MAX)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        guard.words(statement);
        date(setting);
    }

    private static String statement(JsonNode setting) {
        return setting.path("statement").asText("").trim();
    }

    private LocalDate date(JsonNode setting) {
        try {
            LocalDate date = LocalDate.parse(setting.path("date").asText()), today = LocalDate.now(clock.withZone(zone));
            if (date.isAfter(today) && !date.isAfter(today.plusDays(LONGEST_DAYS)))
                return date;
        } catch (DateTimeParseException ignored) { /* 和选错了日子一样处理 */ }
        throw new BusinessException(ResultCodeEnum.PROPHECY_DATE);
    }

    /** 没另外写预言，标题就是预言。存一份，以后改标题也不会变 */
    @Override
    public void create(DiscussPost post, JsonNode setting) {
        String statement = statement(setting);
        Date check = Date.from(date(setting).atStartOfDay(zone).toInstant());
        mapper.add(post.getId(), post.getUserId(), statement.isEmpty() ? post.getTitle() : statement, check, Date.from(check.toInstant().plus(VOTING)));
    }

    private Date now() {
        return Date.from(clock.instant());
    }

    /** 按时间算，不等定时任务，所以一到点就能投 */
    static String phase(Prophecy prophecy, Date now) {
        if (SETTLED.equals(prophecy.phase()))
            return SETTLED;
        if (now.before(prophecy.checkTime()))
            return OPEN;
        return now.before(prophecy.settleTime()) ? CHECKING : COUNTING;
    }

    private String day(Prophecy prophecy) {
        return LocalDate.ofInstant(prophecy.checkTime().toInstant(), zone).toString();
    }

    static String result(int right, int wrong) {
        if (right + wrong < ENOUGH || right == wrong)
            return UNSURE;
        return right > wrong ? RIGHT : WRONG;
    }

    @Override
    public ProphecyVO view(DiscussPost post, Long me) {
        Prophecy prophecy = mapper.find(post.getId());
        if (prophecy == null)
            return null;
        String phase = phase(prophecy, now());
        Count stances = mapper.stances(List.of(post.getId())).stream().findFirst().orElse(new Count(post.getId(), 0, 0));
        Count votes = OPEN.equals(phase) ? new Count(post.getId(), 0, 0) : mapper.verdicts(post.getId());
        Boolean judged = me == null || OPEN.equals(phase) ? null : mapper.verdict(post.getId(), me);
        boolean shown = !CHECKING.equals(phase) || judged != null || prophecy.authorId().equals(me);
        return new ProphecyVO(prophecy.statement().equals(post.getTitle()) ? null : prophecy.statement(), day(prophecy), prophecy.checkTime(), prophecy.settleTime(), phase, prophecy.result(),
                stances.yes(), stances.no(), me == null ? null : mapper.stance(post.getId(), me), judged,
                shown ? votes.yes() : null, shown ? votes.no() : null, votes.yes() + votes.no());
    }

    @Override
    public Map<Long, ProphecyVO.Card> cards(List<DiscussPost> posts) {
        List<Long> ids = posts.stream().map(DiscussPost::getId).toList();
        Map<Long, Count> stances = mapper.stances(ids).stream().collect(Collectors.toMap(Count::postId, Function.identity()));
        Date now = now();
        return mapper.findAll(ids).stream().collect(Collectors.toMap(Prophecy::postId, prophecy -> {
            Count count = stances.getOrDefault(prophecy.postId(), new Count(prophecy.postId(), 0, 0));
            return new ProphecyVO.Card(day(prophecy), prophecy.checkTime(), phase(prophecy, now), prophecy.result(), count.yes(), count.no());
        }));
    }

    /** 说信不信。到日子之前可以改。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProphecyVO believe(Long postId, Long me, boolean believe) {
        DiscussPost post = ready(postId, me, OPEN);
        mapper.believe(postId, me, believe);
        return view(post, me);
    }

    /** 说中了还是没说中。有结果之前可以改。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProphecyVO judge(Long postId, Long me, boolean right) {
        DiscussPost post = ready(postId, me, CHECKING);
        mapper.judge(postId, me, right);
        return view(post, me);
    }

    private DiscussPost ready(Long postId, Long me, String wanted) {
        DiscussPost post = gate.see(postId, PlayKindEnum.PROPHECY);
        Prophecy prophecy = mapper.lock(postId);
        if (prophecy == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (prophecy.authorId().equals(me))
            throw new BusinessException(ResultCodeEnum.PROPHECY_OWN);
        if (!wanted.equals(phase(prophecy, now())))
            throw new BusinessException(ResultCodeEnum.PROPHECY_NOT_YET);
        return post;
    }

    public List<Long> due() {
        return mapper.due(now());
    }

    public List<Long> overdue() {
        return mapper.overdue(now());
    }

    /** 到日子了，请表过态的人回来说中没说中 */
    public void startChecking(Long postId) {
        Date now = now();
        if (mapper.startChecking(postId, now, Date.from(now.toInstant().plus(AT_LEAST))) == 0)
            return;
        Prophecy prophecy = mapper.find(postId);
        Map<String, Object> content = Map.of("title", prophecy.statement());
        notifier.send(prophecy.authorId(), prophecy.authorId(), "PROPHECY_DUE_MINE", content, postId, null);
        for (Long person : mapper.people(postId, prophecy.authorId(), null))
            notifier.send(prophecy.authorId(), person, "PROPHECY_DUE", content, postId, null);
    }

    public void settle(Long postId) {
        Prophecy settled = transaction.execute(status -> {
            Prophecy prophecy = mapper.lock(postId);
            if (prophecy == null || !COUNTING.equals(phase(prophecy, now())))
                return null;
            Count votes = mapper.verdicts(postId);
            String result = result(votes.yes(), votes.no());
            mapper.settle(postId, result);
            return new Prophecy(postId, prophecy.authorId(), prophecy.statement(), prophecy.checkTime(), prophecy.settleTime(), SETTLED, result);
        });
        if (settled == null)
            return;
        Long author = settled.authorId();
        Map<String, Object> content = Map.of("title", settled.statement(), "result", settled.result());
        notifier.send(author, author, "PROPHECY_RESULT", content, postId, null);
        if (!RIGHT.equals(settled.result()))
            return;
        badges.check(author, TitleConditionTypeEnum.PROPHECY);
        for (Long believer : mapper.people(postId, author, true))
            notifier.send(author, believer, "PROPHECY_BELIEVED", content, postId, null);
    }

    @Override
    public void restored(DiscussPost post) {
        Date now = now();
        mapper.giveTime(post.getId(), Date.from(now.toInstant().plus(VOTING)), now);
    }
}
