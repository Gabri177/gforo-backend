package com.yugao.service.business.play.challenge;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.converter.UserConverter;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.ChallengeMapper;
import com.yugao.mapper.play.ChallengeMapper.*;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.business.play.PlayGate;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.play.PostPlay;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.vo.play.ChallengeVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 组队打卡。每一队从成立那天开始自己数日子，所以什么时候来都能参加：点一下就有队，没有空位就新开一队。
 * 每人每天打一次卡，打够八成的天数就算坚持下来，得徽章。
 */
@Component
@RequiredArgsConstructor
public class Challenges implements PostPlay {

    private static final Set<Integer> DAYS = Set.of(7, 14, 21, 30);
    private static final int GOAL_MAX = 60, SMALLEST = 2, BIGGEST = 6, NOTE_MAX = 60;
    public static final int PAGE = 6;

    private final ChallengeMapper mapper;
    private final PlayGate gate;
    private final PlayNotifier notifier;
    private final AutoBadges badges;
    private final ContentGuard guard;
    private final MuteService muteService;
    private final CommunityMapper communityMapper;
    private final DiscussPostService discussPostService;
    private final UserService userService;
    private final TransactionTemplate transaction;
    /** 测试里换成别的时间 */
    Clock clock = Clock.systemUTC();
    @Value("${gforo.time-zone}")
    ZoneId zone;

    @Override
    public PlayKindEnum kind() {
        return PlayKindEnum.CHALLENGE;
    }

    /** 队友要认得出彼此，坚持完还有徽章 */
    @Override
    public boolean anonymous() {
        return false;
    }

    private static String goal(JsonNode setting) {
        return setting.path("goal").asText("").trim();
    }

    @Override
    public void check(JsonNode setting, Long userId) {
        String goal = goal(setting);
        int size = setting.path("size").asInt();
        if (goal.length() > GOAL_MAX || !DAYS.contains(setting.path("days").asInt()) || size < SMALLEST || size > BIGGEST)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        guard.words(goal);
    }

    /** 没另外写目标，标题就是目标 */
    @Override
    public void create(DiscussPost post, JsonNode setting) {
        String goal = goal(setting);
        mapper.add(post.getId(), goal.isEmpty() ? post.getTitle() : goal, setting.path("days").asInt(), setting.path("size").asInt());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    /** 八成，不满一天的往上算：7 天要 6 天，30 天要 24 天 */
    static int needed(int days) {
        return (days * 4 + 4) / 5;
    }

    /** 头几天还能加入：最晚这一天来，一天不落刚好够 */
    static int joinDays(int days) {
        return days - needed(days) + 1;
    }

    static int dayOf(LocalDate start, LocalDate today, int days) {
        return (int) Math.min(days, Math.max(1, ChronoUnit.DAYS.between(start, today) + 1));
    }

    /** 从第一天到今天，每天一个字 */
    static String marks(Set<LocalDate> done, LocalDate start, int days) {
        StringBuilder marks = new StringBuilder(days);
        for (int day = 0; day < days; day++)
            marks.append(done.contains(start.plusDays(day)) ? '1' : '0');
        return marks.toString();
    }

    // —— 看

    @Override
    public ChallengeVO view(DiscussPost post, Long me) {
        Totals totals = mapper.totals(List.of(post.getId())).stream().findFirst().orElse(null);
        if (totals == null)
            return null;
        Long active = me == null ? null : mapper.myTeam(post.getId(), me);
        Long mine = active != null || me == null ? active : mapper.lastTeam(post.getId(), me);
        return new ChallengeVO(totals.goal().equals(post.getTitle()) ? null : totals.goal(), totals.days(), totals.size(), needed(totals.days()), joinDays(totals.days()), totals.people(), totals.finished(),
                mine == null ? null : mine(mine, totals.days(), me), teams(post.getId(), mine, me, totals.days(), 0));
    }

    private ChallengeVO.Mine mine(Long teamId, int days, Long me) {
        LocalDate today = today();
        Team team = mapper.team(teamId, today);
        int day = dayOf(team.startDate(), today, days);
        Map<Long, Map<LocalDate, CheckIn>> done = mapper.checkIns(teamId).stream()
                .collect(Collectors.groupingBy(CheckIn::userId, Collectors.toMap(CheckIn::day, Function.identity())));
        Set<Long> nudged = team.done() ? Set.of() : new HashSet<>(mapper.nudged(teamId, today));
        List<Member> members = mapper.members(List.of(teamId));
        Map<Long, SimpleUserVO> users = users(members);
        List<ChallengeVO.Mate> mates = members.stream().map(member -> {
            Map<LocalDate, CheckIn> own = done.getOrDefault(member.userId(), Map.of());
            CheckIn now = own.get(today);
            return new ChallengeVO.Mate(users.get(member.userId()), member.userId().equals(me), marks(own.keySet(), team.startDate(), day),
                    now != null, now == null ? null : now.note(), nudged.contains(member.userId()), member.finished());
        }).sorted(Comparator.comparing(mate -> !mate.me())).toList();
        return new ChallengeVO.Mine(teamId, team.number(), day, team.endDate().toString(), team.checkIns(), seats(team, today), team.done(), mates);
    }

    private static int seats(Team team, LocalDate today) {
        return team.done() || today.isAfter(team.lastJoin()) ? 0 : team.size() - team.members();
    }

    private Map<Long, SimpleUserVO> users(List<Member> members) {
        List<Long> ids = members.stream().map(Member::userId).distinct().toList();
        return ids.isEmpty() ? Map.of() : userService.getUsersByIds(ids).stream().collect(Collectors.toMap(User::getId, UserConverter::toSimpleVO));
    }

    public ChallengeVO.Teams teams(Long postId, Long me, int from) {
        gate.see(postId, PlayKindEnum.CHALLENGE);
        Totals totals = mapper.totals(List.of(postId)).stream().findFirst().orElseThrow(() -> new BusinessException(ResultCodeEnum.POST_NOT_FOUND));
        Long active = me == null ? null : mapper.myTeam(postId, me);
        return teams(postId, active != null || me == null ? active : mapper.lastTeam(postId, me), me, totals.days(), Math.max(0, from));
    }

    private ChallengeVO.Teams teams(Long postId, Long mine, Long me, int days, int from) {
        LocalDate today = today();
        List<Team> found = mapper.teams(postId, mine, today, from, PAGE + 1);
        List<Team> teams = found.size() > PAGE ? found.subList(0, PAGE) : found;
        if (teams.isEmpty())
            return new ChallengeVO.Teams(List.of(), false);
        List<Long> ids = teams.stream().map(Team::id).toList();
        List<Member> members = mapper.members(ids);
        Map<Long, SimpleUserVO> users = users(members);
        Set<Long> uneasy = me == null ? Set.of() : new HashSet<>(mapper.uneasy(ids, me));
        Map<Long, List<SimpleUserVO>> byTeam = members.stream().filter(member -> users.containsKey(member.userId()))
                .collect(Collectors.groupingBy(Member::teamId, Collectors.mapping(member -> users.get(member.userId()), Collectors.toList())));
        return new ChallengeVO.Teams(teams.stream().map(team -> new ChallengeVO.Team(team.id(), team.number(), dayOf(team.startDate(), today, days), team.checkIns(), team.today(),
                uneasy.contains(team.id()) ? 0 : seats(team, today), team.done(), byTeam.getOrDefault(team.id(), List.of()))).toList(), found.size() > PAGE);
    }

    @Override
    public Map<Long, ChallengeVO.Card> cards(List<DiscussPost> posts) {
        return mapper.totals(posts.stream().map(DiscussPost::getId).toList()).stream()
                .collect(Collectors.toMap(Totals::postId, totals -> new ChallengeVO.Card(totals.days(), totals.size(), totals.people(), totals.finished())));
    }

    // —— 入队、退队

    /** @param teamId 想去哪一队，空的就是不挑；fresh 是自己开一队 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ChallengeVO join(Long postId, Long me, Long teamId, boolean fresh) {
        DiscussPost post = gate.enter(postId, PlayKindEnum.CHALLENGE);
        Challenge challenge = mapper.lock(postId);
        if (challenge == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        LocalDate today = today();
        Long team = teamId != null ? teamId : fresh ? null : mapper.anyOpen(postId, me, today);
        if (team == null)
            team = open(challenge, today);
        if (mapper.sit(team, postId, me, today) == 0)
            throw new BusinessException(ResultCodeEnum.TEAM_FULL);
        if (mapper.join(team, me, postId, Date.from(clock.instant())) == 0)
            throw new BusinessException(ResultCodeEnum.TEAM_ALREADY);
        return view(post, me);
    }

    private Long open(Challenge challenge, LocalDate today) {
        int number = challenge.teams() + 1;
        mapper.numbered(challenge.postId(), number);
        mapper.addTeam(challenge.postId(), number, challenge.size(), today, today.plusDays(joinDays(challenge.days()) - 1L), today.plusDays(challenge.days() - 1L));
        return mapper.teamId(challenge.postId(), number);
    }

    /** 只能自己退，别人赶不走。打过的卡一起带走，人走光了这一队就没有了。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ChallengeVO leave(Long postId, Long me) {
        DiscussPost post = gate.see(postId, PlayKindEnum.CHALLENGE);
        mapper.lock(postId);
        Long team = mapper.myTeam(postId, me);
        if (team == null || mapper.leave(team, me) == 0)
            throw new BusinessException(ResultCodeEnum.TEAM_NOT_IN);
        mapper.forget(team, me);
        mapper.stand(team);
        mapper.dropEmpty(team);
        return view(post, me);
    }

    // —— 打卡、提醒

    /** 每天一次，已经打过就只改那句话。 */
    public ChallengeVO checkIn(Long postId, Long me, String text) {
        String note = text == null || text.isBlank() ? null : text.trim();
        if (note != null) {
            if (note.length() > NOTE_MAX)
                throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
            guard.words(note);
            muteService.check(me);
        }
        DiscussPost post = gate.see(postId, PlayKindEnum.CHALLENGE);
        Long everyone = transaction.execute(status -> {
            Team team = running(postId, me);
            LocalDate today = today();
            mapper.checkIn(team.id(), me, today, note);
            // 最后一天全队都打完了，不用等到半夜
            Team now = mapper.team(team.id(), today);
            return today.equals(now.endDate()) && now.today() >= now.members() ? team.id() : null;
        });
        if (everyone != null)
            end(everyone);
        return view(post, me);
    }

    /** 我正在参加、还没结束的那一队，锁住它，不会一边打卡一边结束。 */
    private Team running(Long postId, Long me) {
        Long id = mapper.myTeam(postId, me);
        LocalDate today = today();
        if (id == null || mapper.lockTeam(id) == null)
            throw new BusinessException(ResultCodeEnum.TEAM_NOT_IN);
        Team team = mapper.team(id, today);
        if (team.done() || today.isAfter(team.endDate()))
            throw new BusinessException(ResultCodeEnum.PLAY_OVER);
        return team;
    }

    /** 轻轻提醒一下还没打卡的队友。一个人一天只会收到一次，已经有人提醒过也算成功。 */
    public ChallengeVO nudge(Long postId, Long me, Long mate) {
        DiscussPost post = gate.see(postId, PlayKindEnum.CHALLENGE);
        boolean first = Boolean.TRUE.equals(transaction.execute(status -> {
            Team team = running(postId, me);
            if (mate.equals(me) || !team.id().equals(mapper.myTeam(postId, mate)))
                throw new BusinessException(ResultCodeEnum.TEAM_NOT_IN);
            if (mapper.checkedIn(team.id(), mate, today()) > 0)
                throw new BusinessException(ResultCodeEnum.NUDGE_NOT_NEEDED);
            return mapper.nudge(team.id(), mate, today(), me) > 0;
        }));
        if (first && !communityMapper.hasBlocked(mate, me))
            notifier.send(me, mate, "CHALLENGE_NUDGE", Map.of("title", post.getTitle()), postId, null);
        return view(post, me);
    }

    // —— 结束

    public List<Long> due() {
        return mapper.due(today());
    }

    public void finish(Long teamId) {
        end(teamId);
    }

    private void end(Long teamId) {
        Integer days = transaction.execute(status -> {
            mapper.lockTeam(teamId);
            if (mapper.end(teamId) == 0)
                return null;
            Team team = mapper.team(teamId, today());
            int length = (int) ChronoUnit.DAYS.between(team.startDate(), team.endDate()) + 1;
            mapper.settle(teamId, needed(length));
            return length;
        });
        if (days == null)
            return;
        Team team = mapper.team(teamId, today());
        DiscussPost post = discussPostService.getDiscussPostById(team.postId());
        Map<Long, Long> done = mapper.checkIns(teamId).stream().collect(Collectors.groupingBy(CheckIn::userId, Collectors.counting()));
        for (Member member : mapper.members(List.of(teamId))) {
            if (!member.finished())
                continue;
            badges.check(member.userId(), TitleConditionTypeEnum.CHALLENGE);
            notifier.send(member.userId(), member.userId(), "CHALLENGE_DONE",
                    Map.of("title", post == null ? "" : post.getTitle(), "done", done.getOrDefault(member.userId(), 0L), "days", days), team.postId(), null);
        }
    }
}
