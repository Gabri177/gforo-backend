package com.yugao.service.business.friend;

import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.friend.FriendMapper;
import com.yugao.mapper.friend.FriendMapper.Activity;
import com.yugao.mapper.friend.FriendMapper.Privacy;
import com.yugao.mapper.friend.FriendMapper.Since;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.OnlineUserHandler;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.vo.friend.FriendActivityVO;
import com.yugao.vo.friend.FriendVO;
import com.yugao.vo.friend.FriendsVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 好友：互相关注就是，不用另外申请和同意。 */
@Service
@RequiredArgsConstructor
public class FriendService {

    private static final Privacy OPEN = new Privacy(false, false);
    /** 比普通成员大的就是管理员或版主 */
    private static final int MEMBER_LEVEL = 3;
    /** 动态最多往回翻这么多条 */
    private static final int MOST_ACTIVITY = 1000;

    private final FriendMapper mapper;
    private final UserService userService;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final NotificationService notificationService;
    private final PermissionHandler permissionHandler;
    private final OnlineUserHandler onlineUserHandler;

    public boolean areFriends(Long one, Long other) {
        return mapper.areFriends(one, other);
    }

    // —— 每个人自己的选择
    public Privacy privacy(Long user) {
        Privacy saved = mapper.privacy(user);
        return saved == null ? OPEN : saved;
    }

    public Privacy savePrivacy(Long user, Privacy privacy) {
        mapper.savePrivacy(user, privacy);
        return privacy;
    }

    /** 对方只收好友的私信，我现在写不进去。对方写过的，和管理员找人的，不拦。 */
    public boolean refuses(Long to, Long from) {
        return mapper.refuses(to, from) && permissionHandler.getUserRoleLevel(from) >= MEMBER_LEVEL;
    }

    /** 对方在不在线，不该知道的时候是 null。要是好友，而且两个人都打开了才看得到。 */
    public Boolean online(Long me, Long other) {
        return mapper.areFriends(me, other) ? online(me, List.of(other)).get(other) : null;
    }

    private Map<Long, Boolean> online(Long me, Collection<Long> friends) {
        if (friends.isEmpty() || !privacy(me).showOnline())
            return Map.of();
        Set<Long> showing = mapper.showing(friends);
        Set<Long> here = onlineUserHandler.online(showing);
        return showing.stream().collect(Collectors.toMap(Function.identity(), here::contains));
    }

    // —— 名单
    private Map<Long, SimpleUserVO> people(Collection<Long> ids) {
        return ids.isEmpty() ? Map.of() : userService.getUsersByIds(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(User::getId, UserConverter::toSimpleVO));
    }

    private List<FriendVO> cards(List<Since> rows, Map<Long, Boolean> online) {
        Map<Long, SimpleUserVO> people = people(rows.stream().map(Since::userId).toList());
        return rows.stream().filter(row -> people.containsKey(row.userId()))
                .map(row -> new FriendVO(people.get(row.userId()), row.since(), online.get(row.userId()))).toList();
    }

    public FriendsVO friends(Long me, String name, int page, int size) {
        String escaped = name == null ? "" : name.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        List<Since> rows = mapper.friends(me, escaped, (page - 1) * size, size);
        return new FriendsVO(cards(rows, online(me, rows.stream().map(Since::userId).toList())), mapper.countFriends(me, escaped));
    }

    /** 现在在线的好友。 */
    public List<SimpleUserVO> onlineFriends(Long me, int size) {
        if (!privacy(me).showOnline())
            return List.of();
        List<Long> here = onlineUserHandler.online(mapper.visibleFriends(me)).stream().limit(size).toList();
        Map<Long, SimpleUserVO> people = people(here);
        return here.stream().filter(people::containsKey).map(people::get).toList();
    }

    /** 关注了我，我点一下就能成为好友的人。 */
    public FriendsVO waiting(Long me, int page, int size) {
        return new FriendsVO(cards(mapper.waiting(me, (page - 1) * size, size), Map.of()), mapper.countWaiting(me));
    }

    // —— 动态
    public List<FriendActivityVO> activity(Long me, int page, int size) {
        int offset = (page - 1) * size;
        if (offset >= MOST_ACTIVITY)
            return List.of();
        List<Activity> rows = mapper.activity(me, offset, size, offset + size);
        if (rows.isEmpty())
            return List.of();
        Map<Long, DiscussPost> posts = discussPostService.getDiscussPostsByIds(rows.stream().map(Activity::postId).distinct().toList())
                .stream().collect(Collectors.toMap(DiscussPost::getId, Function.identity()));
        List<Long> replies = rows.stream().filter(row -> !row.post()).map(Activity::id).toList();
        Map<Long, Comment> comments = replies.isEmpty() ? Map.of() : commentService.findCommentsByIds(replies)
                .stream().collect(Collectors.toMap(Comment::getId, Function.identity()));
        Map<Long, SimpleUserVO> people = people(rows.stream().map(Activity::userId).toList());
        return rows.stream().filter(row -> posts.containsKey(row.postId()) && (row.post() || comments.containsKey(row.id()))).map(row -> {
            DiscussPost post = posts.get(row.postId());
            return new FriendActivityVO(people.get(row.userId()), post.getId(), post.getTitle(), row.post() ? null : row.id(),
                    row.post() ? post.getContent() : comments.get(row.id()).getContent(), row.createTime());
        }).toList();
    }

    // —— 通知
    /** me 关注了 other 以后，告诉 other。对方早就关注了我，就说成为好友了。来回取消再关注，每种只说一次。 */
    public void followed(Long me, Long other) {
        boolean friends = mapper.areFriends(me, other);
        NotificationTypeEnum type = friends ? NotificationTypeEnum.FRIEND : NotificationTypeEnum.FOLLOW;
        // 同一个人、同一件事只留一条，所以两种通知记在不同的编号上
        Long about = friends ? other : me;
        if (notificationService.get(me, other, about, EntityTypeEnum.NULL, type) != null)
            return;
        Notification not = new Notification();
        not.setSenderId(me);
        not.setTargetId(other);
        not.setType(type);
        not.setEntityType(EntityTypeEnum.NULL);
        not.setEntityId(about);
        not.setStatus(StatusEnum.NORMAL);
        notificationService.addNotification(not);
    }
}
