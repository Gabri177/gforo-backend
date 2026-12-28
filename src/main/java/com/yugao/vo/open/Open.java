package com.yugao.vo.open;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yugao.enums.ReactionKindEnum;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 开放接口给外面的样子，和网站自己用的分开，网站怎么改都不影响已经写好的程序。
 * 只能加字段，不能改名、改意思或者去掉。时间都是 UTC。
 */
public interface Open {

    /** 匿名板块里的人：只有 anonymous 和 alias（同一个帖子里一直是同一个数），别的都是 null。 */
    record User(Long id, String username, String name, String avatar, @JsonInclude(JsonInclude.Include.NON_NULL) Boolean anonymous,
                @JsonInclude(JsonInclude.Include.NON_NULL) Integer alias) {
    }

    record Token(String name, List<String> scopes, Instant expiresAt) {
    }

    record Me(Long id, String username, String name, String avatar, String bio, Token token) {
    }

    /** friend 是互相关注。online 是 null 就是不知道，要两个人都愿意让好友看到才有。 */
    record Profile(Long id, String username, String name, String avatar, String bio, Instant joinedAt, long following, long followers,
                   boolean followedByMe, boolean followsMe, boolean friend, Boolean online) {
    }

    record Board(Long id, String name, String description, boolean anonymous, Instant closesAt, long posts, long replies) {
    }

    /** via 是哪个令牌代发的，null 是本人发的，空字是匿名板块里有令牌代发、但不说名字。play 是玩法，普通帖子是 null。 */
    record PostItem(Long id, String url, String title, String excerpt, User author, Long boardId, Instant createdAt, Instant lastReplyAt,
                    int likes, long replies, boolean pinned, boolean featured, boolean locked, String play, String via) {
    }

    record Post(Long id, String url, String title, String content, User author, Long boardId, Instant createdAt, int likes, boolean liked,
                Map<ReactionKindEnum, Long> reactions, boolean following, boolean pinned, boolean featured, boolean locked, String play, String via,
                List<Reply> comments, Page<Reply> replies) {
    }

    /** 一层楼，或者楼里的一条。replies 只有楼层才有。 */
    record Reply(Long id, User author, User to, String content, String quote, Instant createdAt, int likes, boolean liked,
                 Map<ReactionKindEnum, Long> reactions, String via, @JsonInclude(JsonInclude.Include.NON_NULL) List<Reply> replies) {
    }

    record ReplyHit(Long id, String url, User author, String content, Instant createdAt, Long postId, String postTitle) {
    }

    record Page<T>(List<T> items, int page, int size, long total) {
    }

    record Topic(String name, long posts, long replies) {
    }

    record Friend(User user, Instant since, Boolean online) {
    }

    /** 好友发的帖子（replyId 是 null）或回复 */
    record Activity(User user, Long postId, String postTitle, Long replyId, String excerpt, Instant createdAt) {
    }

    record Message(Long id, Long from, Long to, String content, Instant createdAt, boolean mine, String via) {
    }

    record Conversation(User user, Message lastMessage, long unread) {
    }

    /** 从新到旧往回翻，before 填最前面那条的编号 */
    record Messages(List<Message> items, boolean more) {
    }

    /** markdown 是可以直接放进帖子、回复里的写法 */
    record File(String key, String url, String name, long size, boolean image, Integer width, Integer height, String markdown) {
    }

    /** 分块上传。received 是已经收到多少，下一块就从这里开始。传完了 file 才有。 */
    record Upload(String key, long received, long pieceSize, File file) {
    }

    record Notice(Long id, String type, User from, Long postId, String postTitle, Long replyId, String text, Instant createdAt, boolean read) {
    }

    /** 实时连接和收件箱给的一件事。type 是 message、notification、post 或 reply，data 跟着它变。id 是收到这件以后的位置。 */
    record Event(String id, String type, Object data) {
    }

    /** 上次之后的新事。next 是看完这些以后的位置，more 是后面还有，skipped 是离开太久、前面有一段没有给的种类。 */
    record Inbox(List<Event> items, String next, boolean more, List<String> skipped) {
        public Inbox(List<Event> items, String next, boolean more) {
            this(items, next, more, List.of());
        }

        public Inbox without(List<String> kinds) {
            return new Inbox(items, next, more, kinds);
        }
    }

    /** 新写的东西的编号和地址 */
    record Created(Long id, String url) {
    }
}
