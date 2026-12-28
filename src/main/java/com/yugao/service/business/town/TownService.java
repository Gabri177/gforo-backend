package com.yugao.service.business.town;

import com.yugao.domain.board.Board;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.board.BoardMapper;
import com.yugao.mapper.town.TownMapper;
import com.yugao.mapper.town.TownMapper.*;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.handler.PostCards;
import com.yugao.util.common.Memo;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.town.TownVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 小镇的城市、天气和那年今日。对所有人都一样，所以算一次用几分钟，来看的人再多也不多查。 */
@Service
public class TownService {

    private static final Duration CITY = Duration.ofMinutes(3), MEMORIES = Duration.ofMinutes(10);
    /** 天气和多少天以前比 */
    private static final int HISTORY_DAYS = 30, USUAL_DAYS = 14;
    private static final int EACH_DAY = 3, MOST = 9;

    private final TownMapper mapper;
    private final BoardMapper boardMapper;
    private final BoardService boardService;
    private final PostCards postCards;
    private final LikePulse likes;
    private final ZoneId zone;
    private final Memo<TownVO> town = new Memo<>(CITY, this::build);
    private final Memo<List<Long>> memories = new Memo<>(MEMORIES, this::findMemories);

    public TownService(TownMapper mapper, BoardMapper boardMapper, BoardService boardService, PostCards postCards, LikePulse likes, @Value("${gforo.time-zone}") ZoneId zone) {
        this.mapper = mapper;
        this.boardMapper = boardMapper;
        this.boardService = boardService;
        this.postCards = postCards;
        this.likes = likes;
        this.zone = zone;
    }

    public TownVO town() {
        return town.get();
    }

    /** 记住的只有编号，每次都重新拿内容：刚删掉的、刚隐藏的板块里的，马上就看不到了。 */
    public List<CurrentPageItemVO> memories() {
        List<Long> ids = memories.get();
        Map<Long, CurrentPageItemVO> cards = postCards.of(ids);
        return ids.stream().map(cards::get).filter(Objects::nonNull).toList();
    }

    private TownVO build() {
        Date today = start(LocalDate.now(zone)), week = Date.from(Instant.now().minus(Duration.ofDays(7)));
        Map<Long, BoardMapper.Totals> totals = by(boardMapper.totals(), BoardMapper.Totals::boardId);
        Map<Long, Lately> posts = by(mapper.posts(week, today), Lately::boardId), replies = by(mapper.replies(week, today), Lately::boardId);
        Map<Long, Bricks> bricks = by(mapper.bricks(week), Bricks::boardId);
        List<TownVO.District> districts = boardService.getAllBoard(StatusEnum.NORMAL).stream().map(board -> {
            Long id = board.getId();
            BoardMapper.Totals total = totals.getOrDefault(id, new BoardMapper.Totals(id, 0, 0, null));
            Lately post = posts.getOrDefault(id, new Lately(id, 0, 0)), reply = replies.getOrDefault(id, new Lately(id, 0, 0));
            Bricks brick = bricks.getOrDefault(id, new Bricks(id, 0, 0));
            return new TownVO.District(id, board.getName(), board.getCategoryId(), Boolean.TRUE.equals(board.getAnonymous()), board.getCloseTime(),
                    total.posts(), total.replies(), brick.total(), post.week(), reply.week(), brick.week(), post.today() + reply.today());
        }).toList();
        return new TownVO(Weather.of(air()), districts);
    }

    private Weather.Air air() {
        LocalDate today = LocalDate.now(zone);
        Date recently = Date.from(Instant.now().minus(Duration.ofHours(Weather.HOURS)));
        Map<Integer, Long> days = mapper.days(start(today.minusDays(HISTORY_DAYS))).stream().collect(Collectors.toMap(Day::day, Day::said, Long::sum));
        long best = 0, before = 0, spoken = 0;
        for (int day = 0; day < HISTORY_DAYS; day++) {
            long said = days.getOrDefault(day, 0L);
            best = Math.max(best, said);
            spoken += said > 0 ? 1 : 0;
            before += day >= HISTORY_DAYS - USUAL_DAYS ? said : 0;
        }
        Map<ReactionKindEnum, Long> feelings = mapper.feelings(recently).stream().collect(Collectors.toMap(Feeling::kind, Feeling::count));
        return new Weather.Air(mapper.said(recently), before / (USUAL_DAYS * 24.0) * Weather.HOURS, likes.lately(), feelings,
                days.getOrDefault(HISTORY_DAYS, 0L), best, spoken, mapper.busiest(recently));
    }

    /** 先看往年的今天。往年没有的，看前几个月的今天。 */
    private List<Long> findMemories() {
        Date first = mapper.firstPost();
        if (first == null)
            return List.of();
        LocalDate today = LocalDate.now(zone), since = first.toInstant().atZone(zone).toLocalDate();
        List<Long> found = best(SameDay.years(today, since));
        return found.isEmpty() ? best(SameDay.months(today, since)) : found;
    }

    private List<Long> best(List<LocalDate> days) {
        if (days.isEmpty())
            return List.of();
        List<Long> found = mapper.best(days.stream().map(day -> new Span(start(day), start(day.plusDays(1)))).toList(), EACH_DAY);
        return found.stream().limit(MOST).toList();
    }

    private Date start(LocalDate day) {
        return Date.from(day.atStartOfDay(zone).toInstant());
    }

    private static <T> Map<Long, T> by(List<T> rows, Function<T, Long> id) {
        return rows.stream().filter(row -> id.apply(row) != null).collect(Collectors.toMap(id, Function.identity()));
    }
}
