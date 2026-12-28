package com.yugao.service.business.open;

import com.yugao.security.TokenUser;
import com.yugao.vo.open.Open;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 上次之后有什么新的。和实时连接是同一种位置、同一种内容。
 * 给出去不算看过，对方说收到了书签才往前走；中途断掉，下次还能再拿到。
 */
@Service
@RequiredArgsConstructor
public class Inbox {

    private final Bookmarks bookmarks;
    private final OpenEvents events;

    /** @param since 不从书签、从这里往后看，书签不动。翻下一页时用 */
    public Open.Inbox read(String since, int limit) {
        TokenUser me = OpenApi.me();
        if (since != null && !since.isBlank()) {
            OpenEvents.Place wanted = place(since), start = events.within(me, wanted);
            return events.after(me, start, limit).without(events.skipped(me, wanted, start));
        }
        String owner = Bookmarks.owner(me);
        OpenEvents.Place kept = bookmarks.of(owner, events.now()), from = events.within(me, kept);
        Open.Inbox found = events.after(me, from, limit);
        // 没有东西给，就没有东西会丢，直接把和自己无关的跳过去，下次不用从头找。
        // 有东西给，也先把这个令牌看不到的那几样跳过去，以后让它看了，不会把以前的倒出来
        OpenEvents.Place skipped = found.items().isEmpty() ? OpenEvents.Place.parse(found.next()) : from;
        if (!skipped.equals(kept))
            bookmarks.forward(owner, skipped);
        return found.without(events.skipped(me, kept, from));
    }

    /** 收到了。next 可以是上次给的 next，也可以是某一件的 id。 */
    public void seen(String next) {
        TokenUser me = OpenApi.me();
        bookmarks.forward(Bookmarks.owner(me), events.within(me, place(next)));
    }

    private static OpenEvents.Place place(String text) {
        OpenEvents.Place place = OpenEvents.Place.parse(text == null ? null : text.strip());
        if (place == null)
            throw new OpenApi.Refused("this is not a position: use next, or the id of an event, exactly as you got it");
        return place;
    }
}
