package com.yugao.service.business.open;

import com.yugao.enums.TokenScopeEnum;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.security.TokenUser;
import com.yugao.vo.open.Open;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 一条连接接下来该收到什么。不在服务器上存谁收到哪里了：每个事件带着一个位置，断开以后拿着它再来，就从那里接着给，连到哪一台都行。
 * 都是按编号去数据库里取，所以不会因为推送丢了就漏掉。
 */
@Component
@RequiredArgsConstructor
public class OpenEvents {

    /** 一次每样最多取多少条 */
    static final int BATCH = 50;
    /** 帖子、回复和通知是和别的东西一起存的，编号小的可能晚一点才看得到。等这么久再取，才不会跳过 */
    public static final long SETTLE_MS = 2000;
    /** 私信要马上送到，不等。多往回看几个编号，靠记着送过哪些来避免重复 */
    private static final int LOOK_BACK = 50;
    /** 离开太久的，太早的就不补了，连上时会告诉对方少了哪几样。私信按收信的人有索引，翻得远也不慢；帖子和回复要一条一条看，所以近得多 */
    static final int MOST_MISSED = 2000, MOST_MISSED_MESSAGES = 20_000;
    private static final long MOST_MISSED_MS = 7 * 24 * 3600_000L;
    private static final Pattern PLACE = Pattern.compile("(\\d{1,15})\\.(\\d{1,18})\\.(\\d{1,18})\\.(\\d{1,18})\\.(\\d{1,18})");

    private final OpenMapper mapper;
    private final OpenApi api;

    private record Newest(long post, long reply) {
    }

    /** 一次收件箱最多往后找几轮。中间全是看不到的东西时，不会一直找下去 */
    private static final int ROUNDS = 10;
    /** 隔这么久才记一次 settled，要比 SETTLE_MS 长 */
    private static final long NOTE_EVERY = (SETTLE_MS + 500) * 1_000_000;

    /** settled 是几秒前看到的最新编号，到那里为止都存好了。和自己无关的内容，看过一次就跳过去，不用每次从头找 */
    private volatile Newest latest = new Newest(0, 0), settled = latest;
    private volatile long noted = System.nanoTime();

    /** 收到哪里了：通知的时间和编号，私信、帖子、回复的编号。 */
    record Place(long noticeTime, long notice, long message, long post, long reply) {

        /** 写错了返回 null */
        static Place parse(String text) {
            var found = text == null ? null : PLACE.matcher(text);
            if (found == null || !found.matches())
                return null;
            return new Place(Long.parseLong(found.group(1)), Long.parseLong(found.group(2)), Long.parseLong(found.group(3)), Long.parseLong(found.group(4)), Long.parseLong(found.group(5)));
        }

        @Override
        public String toString() {
            return noticeTime + "." + notice + "." + message + "." + post + "." + reply;
        }
    }

    /** 人正开着的板块和帖子。开着的时候，那里新来的也送，和关注的一样 */
    public record Looking(List<Long> boards, List<Long> posts) {
        public static final Looking NOWHERE = new Looking(List.of(), List.of());
        /** 一共最多开着几个 */
        public static final int MOST = 5;

        boolean nowhere() {
            return boards.isEmpty() && posts.isEmpty();
        }
    }

    /** 只留下存在的、看得到的。没有“读”的权限就什么都不留 */
    public Looking allowed(TokenUser me, Looking wanted) {
        if (!me.can(TokenScopeEnum.READ))
            return Looking.NOWHERE;
        return new Looking(wanted.boards.isEmpty() ? List.of() : mapper.openBoards(wanted.boards), wanted.posts.isEmpty() ? List.of() : mapper.openPosts(wanted.posts));
    }

    /** 一条连接的进度。同一时间只有一个线程在用。 */
    public static final class Progress {
        private Place place;
        private final Set<Long> messagesSent = new LinkedHashSet<>();
        /** 收件箱：不记得送过哪些，所以私信也等存好了才给，见 SETTLE_MS */
        private final boolean settledOnly;
        private boolean seeded;
        /** 离开得太久，前面有一段没有补的是哪几样，和事件的种类是同一个名字 */
        private final List<String> skipped;

        private Progress(Place place, boolean settledOnly, List<String> skipped) {
            this.place = place;
            this.settledOnly = settledOnly;
            this.skipped = skipped;
        }

        /** 只说这个令牌本来看得到的 */
        public List<String> skipped(TokenUser me) {
            return visible(me, skipped);
        }

        public String place() {
            return place.toString();
        }
    }

    /** @param since 上次收到的最后一个事件的编号；没有就从现在开始。写错了返回 null */
    public Progress start(String since) {
        long now = System.currentTimeMillis();
        long message = mapper.lastMessage(), post = mapper.lastPost(), reply = mapper.lastReply();
        if (since == null || since.isBlank())
            return new Progress(new Place(now / 1000 * 1000, mapper.lastNotice(), message, post, reply), false, List.of());
        Place last = Place.parse(since);
        if (last == null)
            return null;
        // 只能是过去的位置，也不能太久以前
        Place from = new Place(Math.max(Math.min(last.noticeTime, now), now - MOST_MISSED_MS), last.notice,
                clamp(last.message, message, MOST_MISSED_MESSAGES), clamp(last.post, post, MOST_MISSED), clamp(last.reply, reply, MOST_MISSED));
        return new Progress(from, false, skipped(last, from));
    }

    /** 想从 wanted 接着看，结果只能从 from 开始，中间少了的是哪几样 */
    private static List<String> skipped(Place wanted, Place from) {
        List<String> skipped = new ArrayList<>();
        if (from.message > wanted.message)
            skipped.add("message");
        if (from.noticeTime > wanted.noticeTime)
            skipped.add("notification");
        if (from.post > wanted.post)
            skipped.add("post");
        if (from.reply > wanted.reply)
            skipped.add("reply");
        return skipped;
    }

    /** 没有打开的权限本来就看不到，不用提 */
    private static List<String> visible(TokenUser me, List<String> kinds) {
        return kinds.stream().filter(kind -> me.can(switch (kind) {
            case "message" -> TokenScopeEnum.MESSAGE;
            case "notification" -> TokenScopeEnum.NOTIFY;
            default -> TokenScopeEnum.READ;
        })).toList();
    }

    /** 同 {@link Progress#skipped}，给收件箱用 */
    List<String> skipped(TokenUser me, Place wanted, Place from) {
        return visible(me, skipped(wanted, from));
    }

    /** 现在的位置 */
    Place now() {
        return new Place(System.currentTimeMillis() / 1000 * 1000, mapper.lastNotice(), mapper.lastMessage(), mapper.lastPost(), mapper.lastReply());
    }

    /**
     * 不能是将来的位置。令牌看不到的那几样一直跟着现在走：以后本人让它看私信了，从那时开始，不会把以前的都倒出来。
     * 私信和通知是给自己的，离开多久都补；帖子和回复要在全站里找，太久以前的就不补了。
     */
    Place within(TokenUser me, Place wanted) {
        Place now = now();
        boolean notices = me.can(TokenScopeEnum.NOTIFY) && wanted.noticeTime <= now.noticeTime, read = me.can(TokenScopeEnum.READ);
        return new Place(notices ? wanted.noticeTime : now.noticeTime, notices ? wanted.notice : now.notice,
                me.can(TokenScopeEnum.MESSAGE) ? Math.min(wanted.message, now.message) : now.message,
                read ? clamp(wanted.post, now.post, MOST_MISSED) : now.post, read ? clamp(wanted.reply, now.reply, MOST_MISSED) : now.reply);
    }

    /** 收件箱：从 from 往后最多 limit 件，和实时连接送的一样。next 是看完这些以后的位置。 */
    Open.Inbox after(TokenUser me, Place from, int limit) {
        if (System.nanoTime() - noted > NOTE_EVERY)
            newest();
        Progress progress = new Progress(from, true, List.of());
        List<Open.Event> found = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            Place before = progress.place;
            found.addAll(next(me, progress));
            if (found.size() > limit)
                return new Open.Inbox(List.copyOf(found.subList(0, limit)), found.get(limit - 1).id(), true);
            // 有的看不到，所以没有东西不等于到头了，位置不动了才是
            if (progress.place.equals(before))
                return new Open.Inbox(found, progress.place(), false);
        }
        return new Open.Inbox(found, progress.place(), true);
    }

    private static long clamp(long wanted, long newest, int most) {
        return Math.max(Math.min(wanted, newest), newest - most);
    }

    /** 从上次的地方往后取，已经按先后排好。返回空的就是都送完了。要在 as 里调用。 */
    public List<Open.Event> next(TokenUser me, Progress progress) {
        return next(me, progress, Looking.NOWHERE);
    }

    /** 再加上人正开着的板块和帖子里的 */
    public List<Open.Event> next(TokenUser me, Progress progress, Looking looking) {
        List<Open.Event> events = new ArrayList<>();
        Date until = new Date(System.currentTimeMillis() - SETTLE_MS);
        if (me.can(TokenScopeEnum.MESSAGE))
            messages(me, progress, events);
        if (me.can(TokenScopeEnum.NOTIFY))
            notices(me, progress, until, events);
        if (me.can(TokenScopeEnum.READ)) {
            posts(me, progress, looking, until, events);
            replies(me, progress, looking, until, events);
        }
        return events;
    }

    private void messages(TokenUser me, Progress progress, List<Open.Event> events) {
        long from = progress.place.message;
        if (progress.settledOnly) {
            Date until = new Date(System.currentTimeMillis() - SETTLE_MS);
            say(me, progress, mapper.newMessages(me.getId(), from, BATCH).stream().takeWhile(row -> !row.createTime().after(until)).toList(), events);
            return;
        }
        List<OpenMapper.Message> rows = mapper.newMessages(me.getId(), Math.max(from - LOOK_BACK, 0), BATCH + LOOK_BACK);
        if (!progress.seeded) {
            // 刚连上：编号不比上次大的，都是以前送过的
            rows.stream().map(OpenMapper.Message::id).filter(id -> id <= from).forEach(progress.messagesSent::add);
            progress.seeded = true;
        }
        List<OpenMapper.Message> fresh = rows.stream().filter(row -> progress.messagesSent.add(row.id())).toList();
        if (fresh.isEmpty())
            return;
        while (progress.messagesSent.size() > 4 * (BATCH + LOOK_BACK))
            progress.messagesSent.remove(progress.messagesSent.iterator().next());
        say(me, progress, fresh, events);
    }

    private void say(TokenUser me, Progress progress, List<OpenMapper.Message> fresh, List<Open.Event> events) {
        Map<Long, Open.User> people = api.senders(fresh);
        for (OpenMapper.Message row : fresh) {
            Place at = progress.place;
            progress.place = new Place(at.noticeTime, at.notice, Math.max(at.message, row.id()), at.post, at.reply);
            events.add(new Open.Event(progress.place(), "message", Map.of("from", people.get(row.senderId()), "message", OpenViews.message(row, me.getId()))));
        }
    }

    private void notices(TokenUser me, Progress progress, Date until, List<Open.Event> events) {
        List<OpenMapper.Notice> rows = mapper.newNotices(me.getId(), new Date(progress.place.noticeTime), progress.place.notice, until, BATCH);
        Map<Long, Open.Notice> shown = api.noticesByIds(rows.stream().map(OpenMapper.Notice::id).toList());
        for (OpenMapper.Notice row : rows) {
            Place at = progress.place;
            progress.place = new Place(row.createTime().getTime(), row.id(), at.message, at.post, at.reply);
            if (shown.containsKey(row.id()))
                events.add(new Open.Event(progress.place(), "notification", shown.get(row.id())));
        }
    }

    /** 两边取到的合在一起，按编号排。哪一边取满了就只到它那里，后面的下次再取，不会跳过。 */
    static <T> List<T> together(List<T> one, List<T> two, Function<T, Long> id, int full) {
        if (two.isEmpty())
            return one;
        long until = Stream.of(one, two).filter(rows -> rows.size() >= full).mapToLong(rows -> id.apply(rows.get(rows.size() - 1))).min().orElse(Long.MAX_VALUE);
        Map<Long, T> all = new TreeMap<>();
        Stream.of(one, two).flatMap(List::stream).filter(row -> id.apply(row) <= until).forEach(row -> all.putIfAbsent(id.apply(row), row));
        return List.copyOf(all.values());
    }

    private void posts(TokenUser me, Progress progress, Looking looking, Date until, List<Open.Event> events) {
        long checked = settled.post, after = progress.place.post;
        List<Long> ids = together(mapper.newPosts(me.getId(), after, until, BATCH),
                looking.boards.isEmpty() ? List.of() : mapper.newPostsIn(looking.boards, me.getId(), after, until, BATCH), Function.identity(), BATCH);
        Map<Long, Open.PostItem> shown = api.postsByIds(ids);
        for (Long id : ids) {
            Place at = progress.place;
            progress.place = new Place(at.noticeTime, at.notice, at.message, id, at.reply);
            if (shown.containsKey(id))
                events.add(new Open.Event(progress.place(), "post", shown.get(id)));
        }
        if (ids.size() < BATCH && checked > progress.place.post)
            progress.place = new Place(progress.place.noticeTime, progress.place.notice, progress.place.message, checked, progress.place.reply);
    }

    private void replies(TokenUser me, Progress progress, Looking looking, Date until, List<Open.Event> events) {
        long checked = settled.reply, after = progress.place.reply;
        List<OpenMapper.Reply> rows = together(mapper.newReplies(me.getId(), after, until, BATCH),
                looking.nowhere() ? List.of() : mapper.newRepliesIn(looking.boards, looking.posts, me.getId(), after, until, BATCH), OpenMapper.Reply::id, BATCH);
        Map<Long, Open.ReplyHit> shown = api.repliesByRow(rows);
        for (OpenMapper.Reply row : rows) {
            Place at = progress.place;
            progress.place = new Place(at.noticeTime, at.notice, at.message, at.post, row.id());
            if (shown.containsKey(row.id()))
                events.add(new Open.Event(progress.place(), "reply", shown.get(row.id())));
        }
        if (rows.size() < BATCH && checked > progress.place.reply)
            progress.place = new Place(progress.place.noticeTime, progress.place.notice, progress.place.message, progress.place.post, checked);
    }

    /** 现在最新到哪里了。和上次一样，就是全站都没有新东西，不用一条一条连接去问。 */
    public String newest() {
        Newest now = new Newest(mapper.lastPost(), mapper.lastReply());
        synchronized (this) {
            // 隔得不够久，latest 还不算 settled
            if (System.nanoTime() - noted > NOTE_EVERY) {
                settled = latest;
                latest = now;
                noted = System.nanoTime();
            }
        }
        return mapper.lastMessage() + "." + now.post + "." + now.reply;
    }

    /** 用这个人的身份做一件事。原来的服务都从这里认人，匿名板块也靠它知道是不是自己写的。 */
    public static void as(TokenUser user, Runnable action) {
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
