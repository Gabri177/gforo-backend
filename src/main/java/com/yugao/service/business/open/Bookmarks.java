package com.yugao.service.business.open;

import com.yugao.mapper.open.BookmarkMapper;
import com.yugao.security.TokenUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 每条连接一个书签：看到哪儿了。只记位置，里面有什么要去 {@link Inbox} 问。 */
@Component
@RequiredArgsConstructor
public class Bookmarks {

    /** 连接的书签，后面跟着连接的编号 */
    public static final String OF_CONNECTION = "c:";

    private final BookmarkMapper mapper;

    /** 书签是谁的。同一条连接换多少次令牌都是同一个 */
    public static String owner(TokenUser user) {
        return user.getConnectionId() == null ? "t:" + user.getTokenId() : OF_CONNECTION + user.getConnectionId();
    }

    /** 从来没用过的，就从 now 开始，以前的不补。 */
    OpenEvents.Place of(String owner, OpenEvents.Place now) {
        BookmarkMapper.Row row = mapper.of(owner);
        if (row == null) {
            mapper.start(owner, row(now), new Date());
            row = mapper.of(owner);
        }
        return row == null ? now : new OpenEvents.Place(row.noticeTime(), row.noticeId(), row.messageId(), row.postId(), row.replyId());
    }

    /** 只往前，不往回。 */
    void forward(String owner, OpenEvents.Place place) {
        mapper.forward(owner, row(place), new Date());
    }

    /** 连接断开了、令牌删掉了。owner 是“c:连接编号”或“t:令牌编号”。 */
    public void forget(String owner) {
        mapper.forget(owner);
    }

    private static BookmarkMapper.Row row(OpenEvents.Place place) {
        return new BookmarkMapper.Row(place.noticeTime(), place.notice(), place.message(), place.post(), place.reply());
    }
}
