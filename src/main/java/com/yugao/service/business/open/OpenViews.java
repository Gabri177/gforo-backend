package com.yugao.service.business.open;

import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.mapper.reaction.ReactionMapper;
import com.yugao.util.content.PlainText;
import com.yugao.vo.comment.CommentHitsVO;
import com.yugao.vo.comment.CommentVO;
import com.yugao.vo.file.UploadFileVO;
import com.yugao.vo.friend.FriendActivityVO;
import com.yugao.vo.notification.UserNotificationVO;
import com.yugao.vo.open.Open;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.post.PlayVO;
import com.yugao.vo.post.PostDetailVO;
import com.yugao.vo.post.SimpleDiscussPostVO;
import com.yugao.vo.user.SimpleUserVO;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** 把网站自己用的数据，换成开放接口的样子。 */
final class OpenViews {

    /** 分块上传时，建议一块多大。和网站一样 */
    static final long PIECE = 8L * 1024 * 1024;
    private static final int EXCERPT = 200;

    private OpenViews() {
    }

    static Instant time(Date date) {
        return date == null ? null : Instant.ofEpochMilli(date.getTime());
    }

    static String postUrl(Long id) {
        return "/post/" + id;
    }

    static String replyUrl(Long post, Long reply) {
        return postUrl(post) + "?reply=" + reply;
    }

    static Open.User user(SimpleUserVO user) {
        if (user == null)
            return null;
        if (user.getAlias() != null)
            return new Open.User(null, null, null, null, true, user.getAlias());
        return new Open.User(user.getId(), user.getUsername(), user.getNickname(), user.getHeaderUrl(), null, null);
    }

    /** 去掉排版符号、图片和网址，只留开头一小段。盖住的剧透不露出来。 */
    static String excerpt(String markdown) {
        return PlainText.start(markdown, EXCERPT);
    }

    private static boolean pinned(Integer type) {
        return type != null && (type == 1 || type == 3);
    }

    private static boolean featured(Integer type) {
        return type != null && type >= 2;
    }

    private static String play(PlayVO play) {
        return play == null ? null : play.kind().name().toLowerCase(Locale.ROOT);
    }

    static Open.PostItem item(CurrentPageItemVO item) {
        SimpleDiscussPostVO post = item.getDiscussPosts();
        return new Open.PostItem(post.getId(), postUrl(post.getId()), post.getTitle(), excerpt(post.getContent()), user(item.getUser()), post.getBoardId(),
                time(post.getCreateTime()), time(post.getLastReplyTime()), item.getLikeCount() == null ? 0 : item.getLikeCount(),
                item.getCommentCount() == null ? 0 : item.getCommentCount(), pinned(post.getType()), featured(post.getType()),
                Boolean.TRUE.equals(post.getLocked()), play(item.getPlay()), post.getVia());
    }

    /** reactions 的键是哪条回复，主楼是 0 */
    static Map<Long, Map<ReactionKindEnum, Long>> reactions(List<ReactionMapper.Total> totals) {
        return totals.stream().collect(Collectors.groupingBy(ReactionMapper.Total::commentId, Collectors.toMap(ReactionMapper.Total::kind, ReactionMapper.Total::count)));
    }

    static Open.Reply inner(CommentVO reply, Map<Long, Map<ReactionKindEnum, Long>> reactions) {
        return new Open.Reply(reply.getId(), user(reply.getAuthor()), user(reply.getTargetUserInfo()), reply.getContent(), reply.getQuote(), time(reply.getCreateTime()),
                reply.getLikeCount(), Boolean.TRUE.equals(reply.getIsLike()), reactions.getOrDefault(reply.getId(), Map.of()), reply.getVia(), null);
    }

    static Open.Reply floor(PostDetailVO floor, Map<Long, Map<ReactionKindEnum, Long>> reactions) {
        return new Open.Reply(floor.getId(), user(floor.getAuthor()), null, floor.getContent(), null, time(floor.getCreateTime()), floor.getLikeCount(),
                Boolean.TRUE.equals(floor.getIsLike()), reactions.getOrDefault(floor.getId(), Map.of()), floor.getVia(),
                floor.getReplies().stream().map(reply -> inner(reply, reactions)).toList());
    }

    static Open.Post post(PostDetailVO post, Open.Page<Open.Reply> replies, Map<Long, Map<ReactionKindEnum, Long>> reactions) {
        return new Open.Post(post.getId(), postUrl(post.getId()), post.getTitle(), post.getContent(), user(post.getAuthor()), post.getBoardId(), time(post.getCreateTime()),
                post.getLikeCount(), Boolean.TRUE.equals(post.getIsLike()), reactions.getOrDefault(0L, Map.of()), Boolean.TRUE.equals(post.getFavorite()),
                pinned(post.getType()), featured(post.getType()), Boolean.TRUE.equals(post.getLocked()), play(post.getPlay()), post.getVia(),
                post.getReplies().stream().map(reply -> inner(reply, reactions)).toList(), replies);
    }

    static Open.Post withoutFloors(Open.Post post) {
        return new Open.Post(post.id(), post.url(), post.title(), post.content(), post.author(), post.boardId(), post.createdAt(), post.likes(), post.liked(), post.reactions(),
                post.following(), post.pinned(), post.featured(), post.locked(), post.play(), post.via(), post.comments(), new Open.Page<>(List.of(), 1, 1, post.replies().total()));
    }

    static Open.ReplyHit hit(CommentHitsVO.Hit hit) {
        return new Open.ReplyHit(hit.getId(), replyUrl(hit.getPostId(), hit.getId()), user(hit.getAuthor()), hit.getContent(), time(hit.getCreateTime()), hit.getPostId(), hit.getPostTitle());
    }

    static Open.Activity activity(FriendActivityVO row) {
        return new Open.Activity(user(row.user()), row.postId(), row.postTitle(), row.commentId(), excerpt(row.content()), time(row.createTime()));
    }

    static Open.Message message(OpenMapper.Message row, Long me) {
        return new Open.Message(row.id(), row.senderId(), row.receiverId(), row.content(), time(row.createTime()), row.senderId().equals(me), row.via());
    }

    static Open.File file(UploadFileVO file) {
        String url = "/file/" + file.getFileKey();
        String address = file.getWidth() != null && file.getHeight() != null && file.getWidth() > 0 ? url + "#" + file.getWidth() + "x" + file.getHeight() : url;
        // 文件名里的符号会被当成排版，所以换掉。和网站的 lib/files.ts 是同一种写法
        String name = file.getName().replace('[', '(').replace(']', ')').replaceAll("[\\\\`*<>~|]", " ").strip();
        return new Open.File(file.getFileKey(), url, file.getName(), file.getSize(), Boolean.TRUE.equals(file.getImage()), file.getWidth(), file.getHeight(),
                Boolean.TRUE.equals(file.getImage()) ? "![](" + address + ")" : "[" + (name.isEmpty() ? "file" : name) + "](" + address + " \"" + size(file.getSize()) + "\")");
    }

    private static String size(long bytes) {
        double mb = bytes / 1024d / 1024;
        double value = mb >= 1024 ? mb / 1024 : mb >= 1 ? mb : Math.max(bytes / 1024d, 0.1);
        String text = String.format(Locale.ROOT, value < 10 ? "%.1f" : "%.0f", value);
        return (text.endsWith(".0") ? text.substring(0, text.length() - 2) : text) + (mb >= 1024 ? " GB" : mb >= 1 ? " MB" : " KB");
    }

    /** 通知的种类，对外用不会变的英文名 */
    static String kind(Integer type) {
        return switch (NotificationTypeEnum.fromValue(type)) {
            case COMMENT_COMMENT, COMMENT_POST -> "reply";
            case LIKE -> "like";
            case FOLLOW -> "follow";
            case FRIEND -> "friend";
            case MESSAGE -> "message";
            case SYSTEM -> "announcement";
            case ADMIN -> "moderation";
            case BRICK -> "bricks";
            case MENTION -> "mention";
            case FAVORITE -> "followed_post_reply";
            case QUOTE -> "quote";
            case REACTION -> "reaction";
            case PLAY -> "play";
            case CONNECT -> "connection";
        };
    }

    static Open.Notice notice(UserNotificationVO row) {
        Long post = row.getPost() == null ? null : row.getPost().getId();
        // 有些通知的内容是给网页看的数据，不是一句话
        String own = row.getContent() == null || row.getContent().startsWith("{") || row.getContent().matches("\\d*") ? null : row.getContent();
        String text = row.getComment() != null ? excerpt(row.getComment().getContent()) : own != null ? own : row.getPost() != null ? row.getPost().getTitle() : null;
        return new Open.Notice(row.getId(), kind(row.getType()), user(row.getAuthor()), post, row.getPost() == null ? null : row.getPost().getTitle(),
                row.getComment() == null ? null : row.getComment().getId(), text, time(row.getCreateTime()), Boolean.TRUE.equals(row.getIsRead()));
    }
}
