package com.yugao.service.business.play.relay;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.RelayMapper;
import com.yugao.mapper.play.RelayMapper.Passage;
import com.yugao.mapper.play.RelayMapper.Relay;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.business.moderation.BoardRights;
import com.yugao.service.business.play.PlayGate;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.play.PostPlay;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.validator.BoardGate;
import com.yugao.vo.play.RelayVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 故事接龙：楼主写开头，每一轮大家各写一段、各投一票，到时间票最多的接上去，再开始下一轮。
 * 一段一段的和普通回复分开存，楼里照常可以聊别的。匿名板块里也能玩，名字都换成代号。
 */
@Component
@RequiredArgsConstructor
public class Relays implements PostPlay {

    static final String OPEN = "OPEN", WAITING = "WAITING", COUNTING = "COUNTING", DONE = "DONE";
    private static final Set<Integer> HOURS = Set.of(12, 24, 48);
    private static final int FEWEST = 3, MOST = 20, PASSAGE_MAX = 300, FIRST = 6;
    public static final int PAGE = 20;

    private final RelayMapper mapper;
    private final PlayGate gate;
    private final PlayNotifier notifier;
    private final Anonymity anonymity;
    private final ContentGuard guard;
    private final BoardRights rights;
    private final BoardService boardService;
    private final DiscussPostService discussPostService;
    private final UserService userService;
    private final TransactionTemplate transaction;
    /** 测试里换成别的时间 */
    Clock clock = Clock.systemUTC();

    @Override
    public PlayKindEnum kind() {
        return PlayKindEnum.RELAY;
    }

    @Override
    public void check(JsonNode setting, Long userId) {
        int chapters = setting.path("chapters").asInt();
        if (!HOURS.contains(setting.path("hours").asInt()) || chapters < FEWEST || chapters > MOST)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
    }

    @Override
    public void create(DiscussPost post, JsonNode setting) {
        int hours = setting.path("hours").asInt();
        mapper.add(post.getId(), hours, setting.path("chapters").asInt(), after(hours));
    }

    private Date now() {
        return Date.from(clock.instant());
    }

    private Date after(int hours) {
        return Date.from(clock.instant().plus(Duration.ofHours(hours)));
    }

    static String phase(Relay relay, Date now) {
        if (relay.done())
            return DONE;
        if (relay.roundEnd() == null)
            return WAITING;
        return now.before(relay.roundEnd()) ? OPEN : COUNTING;
    }

    // —— 看

    @Override
    public RelayVO view(DiscussPost post, Long me) {
        Relay relay = mapper.find(post.getId());
        if (relay == null)
            return null;
        List<Passage> story = mapper.story(post.getId());
        Passage mine = me == null || relay.done() ? null : mapper.mine(post.getId(), relay.round(), me);
        Long blocker = anonymity.hides(post.getId()) ? null : me;
        List<Passage> candidates = relay.done() ? List.of() : mapper.candidates(post.getId(), relay.round(), blocker, false, 0, FIRST);
        int total = candidates.size() < FIRST ? candidates.size() : mapper.countCandidates(post.getId(), relay.round(), blocker);
        Function<Passage, RelayVO.Passage> show = shower(post, me, Stream.of(story, candidates, mine == null ? List.<Passage>of() : List.of(mine)).flatMap(List::stream).toList());
        return new RelayVO(relay.hours(), relay.chapters(), relay.round(), relay.roundEnd(), phase(relay, now()), story.stream().map(show).toList(),
                new RelayVO.Candidates(total, candidates.stream().map(show).toList()), mine == null ? null : show.apply(mine),
                me == null || relay.done() ? null : mapper.voted(post.getId(), relay.round(), me), me != null && rights.may("comment:delete", post.getBoardId()));
    }

    /** 这一轮的更多几段。 */
    public RelayVO.Candidates candidates(Long postId, Long me, boolean newest, int from) {
        DiscussPost post = gate.see(postId, PlayKindEnum.RELAY);
        Relay relay = mapper.find(postId);
        if (relay == null || relay.done())
            return new RelayVO.Candidates(0, List.of());
        Long blocker = anonymity.hides(postId) ? null : me;
        List<Passage> found = mapper.candidates(postId, relay.round(), blocker, newest, Math.max(0, from), PAGE);
        return new RelayVO.Candidates(mapper.countCandidates(postId, relay.round(), blocker), found.stream().map(shower(post, me, found)).toList());
    }

    private Function<Passage, RelayVO.Passage> shower(DiscussPost post, Long me, List<Passage> passages) {
        List<Long> ids = passages.stream().map(Passage::userId).distinct().toList();
        Map<Long, User> users = ids.isEmpty() ? Map.of() : userService.getUsersByIds(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        Anonymity.Masks masks = anonymity.of(post);
        return passage -> new RelayVO.Passage(passage.id(), passage.round(), masks.show(post.getId(), passage.userId(), users.get(passage.userId())),
                passage.content(), passage.votes(), passage.userId().equals(me), passage.removed());
    }

    @Override
    public Map<Long, RelayVO.Card> cards(List<DiscussPost> posts) {
        return mapper.progress(posts.stream().map(DiscussPost::getId).toList()).stream().collect(Collectors.toMap(RelayMapper.Progress::postId,
                progress -> new RelayVO.Card(progress.chapters(), progress.round(), progress.written(), progress.candidates(), progress.roundEnd(), progress.doneTime() != null)));
    }

    // —— 写和投

    /** 锁住，并确认还在这一轮。round 是页面上看到的那一轮，刚好换轮时不会写错地方。 */
    private Relay lock(Long postId, int round) {
        Relay relay = mapper.lock(postId);
        if (relay == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        String phase = phase(relay, now());
        if (DONE.equals(phase))
            throw new BusinessException(ResultCodeEnum.PLAY_OVER);
        if (COUNTING.equals(phase) || relay.round() != round)
            throw new BusinessException(ResultCodeEnum.ROUND_OVER);
        return relay;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RelayVO write(Long postId, Long me, int round, String text) {
        // 空行最多空一行，免得一段占掉一整屏
        String content = text.trim().replaceAll("\\s*\\n\\s*\\n\\s*", "\n\n");
        if (content.isEmpty() || content.length() > PASSAGE_MAX)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        guard.words(content);
        DiscussPost post = gate.speak(postId, PlayKindEnum.RELAY, me);
        Relay relay = lock(postId, round);
        if (mapper.write(postId, round, me, content, now()) == 0)
            throw new BusinessException(ResultCodeEnum.PASSAGE_WRITTEN);
        anonymity.join(postId, me);
        // 上一轮没人写，等的就是这一段，从现在开始算时间
        if (relay.roundEnd() == null)
            mapper.move(postId, round, after(relay.hours()), null);
        return view(post, me);
    }

    /** 每一轮一人一票，投给别人写的。passageId 是空的就是收回。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RelayVO vote(Long postId, Long me, int round, Long passageId) {
        DiscussPost post = gate.see(postId, PlayKindEnum.RELAY);
        lock(postId, round);
        if (passageId == null) {
            mapper.unvote(postId, round, me);
            return view(post, me);
        }
        Passage passage = mapper.passage(passageId);
        if (passage == null || passage.removed() || !passage.postId().equals(postId) || passage.round() != round)
            throw new BusinessException(ResultCodeEnum.PASSAGE_NOT_FOUND);
        if (passage.userId().equals(me))
            throw new BusinessException(ResultCodeEnum.PASSAGE_OWN);
        mapper.vote(postId, round, me, passageId);
        return view(post, me);
    }

    /**
     * 撤掉一段。这一轮里自己写的，撤了还能重写；楼主可以撤这一轮里别人写的，那个人这一轮就不能再写了；
     * 版主还可以撤掉已经接进故事里的。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RelayVO remove(Long passageId, Long me) {
        Passage passage = mapper.passage(passageId);
        if (passage == null || passage.removed())
            throw new BusinessException(ResultCodeEnum.PASSAGE_NOT_FOUND);
        DiscussPost post = gate.see(passage.postId(), PlayKindEnum.RELAY);
        Relay relay = mapper.lock(post.getId());
        // 锁住以后再看一次，可能刚好被接进故事里了
        passage = mapper.passage(passageId);
        if (passage == null || passage.removed())
            throw new BusinessException(ResultCodeEnum.PASSAGE_NOT_FOUND);
        boolean running = !passage.chosen() && !relay.done() && passage.round() == relay.round();
        if (running && passage.userId().equals(me)) {
            if (COUNTING.equals(phase(relay, now())))
                throw new BusinessException(ResultCodeEnum.ROUND_OVER);
            AdminNote.skip();
            mapper.withdraw(passageId);
        } else {
            boolean host = running && post.getUserId().equals(me);
            if (!host && !rights.may("comment:delete", post.getBoardId()))
                throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
            if (host)
                AdminNote.skip();
            AdminNote.about(post);
            AdminNote.add("content", passage.content());
            mapper.remove(passageId);
        }
        if (running)
            mapper.dropVotes(passageId);
        return view(post, me);
    }

    // —— 换轮

    /** 这一轮的结果。best 是空的，就是没人写。 */
    record Turn(DiscussPost post, Passage best, boolean done) {}

    public List<Long> due() {
        return mapper.due(now());
    }

    public void endRound(Long postId) {
        announce(transaction.execute(status -> {
            Relay relay = mapper.lock(postId);
            DiscussPost post = discussPostService.getDiscussPostById(postId);
            if (relay == null || relay.done() || post == null)
                return null;
            boolean closed = Optional.ofNullable(boardService.getBoardById(post.getBoardId())).map(BoardGate::closed).orElse(true);
            boolean waiting = relay.roundEnd() == null;
            if (waiting ? !closed : now().before(relay.roundEnd()))
                return null;
            return turn(post, relay, closed);
        }), null);
    }

    /** 楼主提前收尾：这一轮票最多的接上去，当作结局。 */
    public RelayVO finish(Long postId, Long me) {
        DiscussPost post = gate.see(postId, PlayKindEnum.RELAY);
        if (!post.getUserId().equals(me))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        announce(transaction.execute(status -> {
            Relay relay = mapper.lock(postId);
            if (relay == null || relay.done())
                throw new BusinessException(ResultCodeEnum.PLAY_OVER);
            Turn turn = turn(post, relay, true);
            if (turn.best() == null && relay.round() == 1)
                throw new BusinessException(ResultCodeEnum.STORY_EMPTY);
            return turn;
        }), me);
        return view(post, me);
    }

    /** 把票最多的接上去，进下一轮。last 是不管接没接满都到此为止。要在锁住 relay 以后调用。 */
    Turn turn(DiscussPost post, Relay relay, boolean last) {
        Passage best = mapper.best(post.getId(), relay.round());
        if (best != null)
            mapper.choose(best.id());
        int next = best == null ? relay.round() : relay.round() + 1;
        boolean done = last || next > relay.chapters();
        // 没人写就先不算时间，等有人写了再开始这一轮
        mapper.move(post.getId(), next, done || best == null ? null : after(relay.hours()), done ? now() : null);
        return new Turn(post, best, done);
    }

    /** 通知写的人。发的人都写成收的人自己，匿名板块里才不会露出楼主。 */
    private void announce(Turn turn, Long except) {
        if (turn == null)
            return;
        Long postId = turn.post().getId(), host = turn.post().getUserId();
        String title = turn.post().getTitle();
        if (!turn.done()) {
            if (turn.best() != null)
                notifier.send(turn.best().userId(), turn.best().userId(), "RELAY_CHOSEN", Map.of("title", title, "chapter", turn.best().round()), postId, null);
            return;
        }
        List<RelayMapper.Share> shares = mapper.contributors(postId);
        for (RelayMapper.Share share : shares)
            notifier.send(share.userId(), share.userId(), "RELAY_DONE", Map.of("title", title, "passages", share.passages()), postId, null);
        if (!host.equals(except) && shares.stream().noneMatch(share -> share.userId().equals(host)))
            notifier.send(host, host, "RELAY_DONE_HOST", Map.of("title", title, "people", shares.size()), postId, null);
    }

    /** 删掉的时候没人能写，恢复以后这一轮重新算时间。 */
    @Override
    @Transactional
    public void restored(DiscussPost post) {
        Relay relay = mapper.lock(post.getId());
        if (relay != null && COUNTING.equals(phase(relay, now())))
            mapper.move(post.getId(), relay.round(), after(relay.hours()), null);
    }
}
