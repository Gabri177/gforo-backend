package com.yugao.service.business.open;

import com.yugao.converter.NotificationConverter;
import com.yugao.domain.board.Board;
import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.token.AccessToken;
import com.yugao.domain.user.User;
import com.yugao.converter.UserConverter;
import com.yugao.dto.comment.CommentToCommentDTO;
import com.yugao.dto.comment.CommentToPostDTO;
import com.yugao.dto.open.OpenRequests;
import com.yugao.dto.post.NewDiscussPostDTO;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.domain.notification.Notification;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.enums.TokenActionEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.mapper.token.AccessTokenMapper;
import com.yugao.result.ResultFormat;
import com.yugao.security.TokenUser;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.board.BoardBusinessService;
import com.yugao.service.business.chat.PrivateMessages;
import com.yugao.service.business.comment.CommentBusinessService;
import com.yugao.service.business.reaction.ReactionService;
import com.yugao.service.business.community.SocialService;
import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.file.FileService;
import com.yugao.service.business.friend.FriendService;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.notification.NotificationBusinessService;
import com.yugao.service.business.post.PostService;
import com.yugao.service.business.search.CommentSearchService;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.mapper.notification.NotificationMapper;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.PostCards;
import com.yugao.service.validator.UserValidator;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.board.BoardInfosVO;
import com.yugao.vo.comment.CommentHitsVO;
import com.yugao.vo.friend.FriendsVO;
import com.yugao.vo.notification.UserNotificationPageVO;
import com.yugao.vo.notification.UserNotificationVO;
import com.yugao.vo.open.Open;
import com.yugao.vo.post.CurrentPageVO;
import com.yugao.vo.post.PostPageVO;
import com.yugao.vo.post.TopicVO;
import com.yugao.vo.user.SimpleUserVO;
import com.yugao.vo.file.UploadProgressVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 开放接口做的事。规矩都在原来的服务里，和从网页上来的一样，这里只换个样子，再记下令牌做了什么。 */
@Service
@RequiredArgsConstructor
public class OpenApi {

    private final PostService postService;
    private final CommentBusinessService replyService;
    private final CommentService comments;
    private final DiscussPostService posts;
    private final BoardBusinessService boardService;
    private final CommentSearchService replySearch;
    private final TopicService topics;
    private final SocialService social;
    private final FriendService friends;
    private final LikeService likes;
    private final ReactionService reactions;
    private final FileService files;
    private final NotificationBusinessService notifications;
    private final NotificationMapper notificationMapper;
    private final PrivateMessages privateMessages;
    private final PrivateChatSessionService sessions;
    private final UserService users;
    private final UserValidator userValidator;
    private final PostCards postCards;
    private final VOBuilder voBuilder;
    private final AccessTokens tokens;
    private final AccessTokenMapper tokenMapper;
    private final OpenMapper mapper;
    private final CommunityMapper community;

    /** 请求写得不对，message 直接告诉写程序的人哪里不对。 */
    public static class Refused extends RuntimeException {
        public Refused(String message) {
            super(message);
        }
    }

    public static TokenUser me() {
        if (SecurityUtils.getLoginUser() instanceof TokenUser user)
            return user;
        throw new BusinessException(ResultCodeEnum.USER_NOT_LOGIN);
    }

    /** 有的服务出错时不抛异常，而是把错误放在结果里。 */
    @SuppressWarnings("unchecked")
    private static <T> T data(ResponseEntity<ResultFormat> response) {
        ResultFormat body = response.getBody();
        if (body == null)
            throw new BusinessException(ResultCodeEnum.SYSTEM_EXCEPTION);
        if (body.getCode() != ResultCodeEnum.SUCCESS.code())
            throw new BusinessException(ResultCodeEnum.fromCode(body.getCode()));
        return (T) body.getData();
    }

    private void did(TokenActionEnum action, Long target, String detail) {
        tokens.did(me(), action, target, detail);
    }

    // —— 我、别人
    public Open.Me whoAmI() {
        TokenUser me = me();
        User user = users.getUserById(me.getId());
        AccessToken token = tokenMapper.selectById(me.getTokenId());
        return new Open.Me(user.getId(), user.getUsername(), user.getNickname(), user.getHeaderUrl(), user.getBio(),
                new Open.Token(me.getTokenName(), me.getScopes().stream().sorted().map(TokenScopeEnum::code).toList(), token == null ? null : OpenViews.time(token.getExpireTime())));
    }

    public Open.Profile profile(Long id) {
        User user = userValidator.validateUserIdExists(id);
        SocialService.FollowState state = social.state(me().getId(), id);
        SimpleUserVO shown = UserConverter.toSimpleVO(user);
        return new Open.Profile(id, shown.getUsername(), shown.getNickname(), shown.getHeaderUrl(), user.getBio(), OpenViews.time(user.getCreateTime()), state.followingCount(), state.followerCount(),
                state.following(), state.followsMe(), state.following() && state.followsMe(), state.online());
    }

    public void followUser(Long id, boolean follow) {
        if (follow) {
            social.follow(me().getId(), id);
            did(TokenActionEnum.FOLLOW, id, users.getUserById(id).getUsername());
        } else {
            social.unfollow(me().getId(), id);
        }
    }

    // —— 板块、帖子
    public List<Open.Board> boards() {
        BoardInfosVO found = data(boardService.getBoardInfoList());
        return found.getBoardInfos().stream().map(board -> new Open.Board(board.getId(), board.getName(), board.getDescription(), Boolean.TRUE.equals(board.getAnonymous()),
                OpenViews.time(board.getCloseTime()), board.getPostCount(), board.getCommentCount())).toList();
    }

    public void followBoard(Long id, boolean follow) {
        social.followBoard(me().getId(), id, follow);
    }

    private static Open.Page<Open.PostItem> items(CurrentPageVO found, int page, int size) {
        return new Open.Page<>(found.getDiscussPosts().stream().map(OpenViews::item).toList(), page, size, found.getTotalRows());
    }

    /** 排法只有这几种，写错了告诉对方有哪些。board 填了就只看这个板块，关注的和好友的不分板块。 */
    public Open.Page<Open.PostItem> feed(String sort, Long board, int page, int size) {
        CurrentPageVO found = switch (sort) {
            case "latest" -> data(board == null ? postService.getFeed(page, size, 0) : postService.getPosts(0L, board, page, size, 0));
            case "liked" -> data(board == null ? postService.getFeed(page, size, 1) : postService.getPosts(0L, board, page, size, 1));
            case "active" -> data(board == null ? postService.getFeed(page, size, 2) : postService.getPosts(0L, board, page, size, 2));
            case "following" -> social.followedPosts(me().getId(), false, page, size);
            case "friends" -> social.followedPosts(me().getId(), true, page, size);
            default -> throw new Refused("sort must be latest, active, liked, following or friends");
        };
        return items(found, page, size);
    }

    /** 看不到的（删掉的、板块关了的）都当成没有。 */
    private DiscussPost visible(Long id) {
        DiscussPost post = posts.getDiscussPostById(id);
        if (post == null || !postCards.allVisible(List.of(id)))
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        return post;
    }

    public Open.Post post(Long id, int page, int size, boolean newestFirst, boolean onlyAuthor) {
        visible(id);
        PostPageVO found = data(postService.getPostDetail(id, (long) page, size, !newestFirst, onlyAuthor));
        Map<Long, Map<ReactionKindEnum, Long>> kinds = OpenViews.reactions(reactions.of(id, me().getId()));
        return OpenViews.post(found.getOriginalPost(), new Open.Page<>(found.getReplies().stream().map(floor -> OpenViews.floor(floor, kinds)).toList(), page, size, found.getTotalRows()), kinds);
    }

    /** 只看一条回复所在的那层楼，连同楼里的每一条。replies.page 是它排在第几层。直接说在帖子下面的不在楼里，要看 comments。 */
    public Open.Post around(Long replyId) {
        Comment reply = comments.findCommentById(replyId);
        Long post = postOf(replyId).getId();
        if (reply.getEntityType() == CommentEntityTypeEnum.POST_FLOOR)
            return OpenViews.withoutFloors(post(post, 1, 1, false, false));
        Long floor = reply.getEntityType() == CommentEntityTypeEnum.POST ? replyId : reply.getEntityId();
        // 正好有人删了前面的一层，就再找一次
        for (int tries = 0; tries < 2; tries++) {
            Open.Post found = post(post, mapper.floorsBefore(floor) + 1, 1, false, false);
            if (found.replies().items().stream().anyMatch(one -> one.id().equals(floor)))
                return found;
        }
        throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
    }

    public Open.Created publish(OpenRequests.NewPost wanted) {
        NewDiscussPostDTO dto = new NewDiscussPostDTO();
        dto.setBoardId(wanted.boardId());
        dto.setTitle(wanted.title().strip());
        dto.setContent(wanted.content());
        Long id = data(postService.publishPost(dto));
        did(TokenActionEnum.POST, id, dto.getTitle());
        return new Open.Created(id, OpenViews.postUrl(id));
    }

    /** to 可以是一层楼，也可以是楼里的一条，该挂在哪里由这里来定，写程序的人不用懂。 */
    public Open.Created reply(Long postId, OpenRequests.NewReply wanted) {
        DiscussPost post = visible(postId);
        Long id;
        if (wanted.to() == null && (wanted.quote() == null || wanted.quote().isBlank())) {
            CommentToPostDTO dto = new CommentToPostDTO();
            dto.setEntityId(postId);
            dto.setContent(wanted.content());
            id = data(replyService.addCommentToPost(dto));
        } else {
            if (wanted.content().length() > 500)
                throw new Refused("a reply to a reply or to a sentence can have at most 500 characters");
            CommentToCommentDTO dto = new CommentToCommentDTO();
            dto.setPostId(postId);
            dto.setContent(wanted.content());
            dto.setQuote(wanted.quote());
            Comment to = wanted.to() == null ? null : comments.findCommentById(wanted.to());
            if (wanted.to() != null && (to == null || to.getStatus() == StatusEnum.DELETED || !postId.equals(to.getPostId())))
                throw new BusinessException(ResultCodeEnum.COMMENT_TARGET_NOT_FOUND);
            if (to == null || to.getEntityType() == CommentEntityTypeEnum.POST_FLOOR) {
                dto.setEntityType(CommentEntityTypeEnum.POST_FLOOR);
                dto.setEntityId(postId);
            } else {
                dto.setEntityType(CommentEntityTypeEnum.POST_COMMENT_FLOOR);
                dto.setEntityId(to.getEntityType() == CommentEntityTypeEnum.POST ? to.getId() : to.getEntityId());
            }
            if (to != null && to.getEntityType() != CommentEntityTypeEnum.POST)
                dto.setReplyToId(to.getId());
            id = data(replyService.addCommentToComment(dto));
        }
        did(TokenActionEnum.REPLY, postId, post.getTitle());
        return new Open.Created(id, OpenViews.replyUrl(postId, id));
    }

    public void followPost(Long id, boolean follow, boolean onlyAuthor) {
        if (follow) {
            DiscussPost post = visible(id);
            social.favorite(me().getId(), id, onlyAuthor);
            did(TokenActionEnum.FOLLOW, id, post.getTitle());
        } else {
            social.unfavorite(me().getId(), id);
        }
    }

    private DiscussPost postOf(Long replyId) {
        Comment reply = comments.findCommentById(replyId);
        if (reply == null || reply.getStatus() == StatusEnum.DELETED)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        return visible(reply.getPostId());
    }

    /**
     * 点赞的服务是“点一下就反过来”。同一个请求同时送来两次（比如超时后又试了一次）会赞上又取消，
     * 所以每次点完都再看一眼，直到是想要的样子。返回有没有改动。
     */
    private static boolean settle(BooleanSupplier now, Runnable flip, boolean wanted) {
        for (int tries = 0; tries < 10; tries++) {
            if (now.getAsBoolean() == wanted)
                return tries > 0;
            flip.run();
        }
        throw new BusinessException(ResultCodeEnum.SYSTEM_EXCEPTION);
    }

    public void likePost(Long id, boolean like) {
        DiscussPost post = visible(id);
        if (settle(() -> likes.checkLikePost(id), () -> likes.likePost(id), like) && like)
            did(TokenActionEnum.LIKE, id, post.getTitle());
    }

    public void likeReply(Long id, boolean like) {
        DiscussPost post = postOf(id);
        if (settle(() -> likes.checkLikeComment(id), () -> likes.likeComment(id), like) && like)
            did(TokenActionEnum.LIKE, post.getId(), post.getTitle());
    }

    public void reactToPost(Long id, ReactionKindEnum kind) {
        visible(id);
        reactions.toPost(me().getId(), id, kind);
    }

    public void reactToReply(Long id, ReactionKindEnum kind) {
        postOf(id);
        reactions.toComment(me().getId(), id, kind);
    }

    // —— 搜索、话题
    public Open.Page<?> search(String text, String type, int page, int size) {
        String word = text.strip();
        if (word.isEmpty() || word.length() > 100)
            throw new Refused("q must have 1 to 100 characters");
        switch (type) {
            case "posts" -> {
                return items(data(postService.searchPost(word, page, size)), page, size);
            }
            case "replies" -> {
                CommentHitsVO found = replySearch.search(word, page, size);
                return new Open.Page<>(found.getHits().stream().map(OpenViews::hit).toList(), page, size, found.getTotalRows());
            }
            case "people" -> {
                List<Open.User> found = users.searchUsersForChat(me().getId(), word, 20).stream().map(UserConverter::toSimpleVO).map(OpenViews::user).toList();
                return new Open.Page<>(found, 1, 20, found.size());
            }
            default -> throw new Refused("type must be posts, replies or people");
        }
    }

    private static Open.Topic topic(TopicVO topic) {
        return new Open.Topic(topic.getName(), topic.getPosts(), topic.getReplies());
    }

    public List<Open.Topic> topics(String text, int size) {
        return topics.find(text, size).stream().map(OpenApi::topic).toList();
    }

    public List<Open.Topic> followedTopics() {
        return topics.followed(me().getId()).stream().map(OpenApi::topic).toList();
    }

    public Open.Page<Open.PostItem> topicPosts(String name, int page, int size) {
        String key = TopicService.keyOf(name);
        return new Open.Page<>(voBuilder.buildCurrentPageItemVOList(topics.posts(key, page, size)).stream().map(OpenViews::item).toList(), page, size, topics.count(key).getPosts());
    }

    public void followTopic(String name, boolean follow) {
        topics.follow(me().getId(), name, follow);
        if (follow)
            did(TokenActionEnum.FOLLOW, null, "#" + name);
    }

    // —— 好友、私信
    private static Open.Page<Open.Friend> people(FriendsVO found, int page, int size) {
        return new Open.Page<>(found.friends().stream().map(row -> new Open.Friend(OpenViews.user(row.user()), OpenViews.time(row.since()), row.online())).toList(), page, size, found.totalRows());
    }

    public Open.Page<Open.Friend> friends(String name, int page, int size) {
        return people(friends.friends(me().getId(), name, page, size), page, size);
    }

    public Open.Page<Open.Friend> waiting(int page, int size) {
        return people(friends.waiting(me().getId(), page, size), page, size);
    }

    public List<Open.Activity> activity(int page, int size) {
        return friends.activity(me().getId(), page, size).stream().map(OpenViews::activity).toList();
    }

    public Open.Page<Open.Conversation> conversations(int page, int size) {
        Long me = me().getId();
        List<OpenMapper.Conversation> rows = mapper.conversations(me, (page - 1) * size, size);
        Map<Long, Open.User> people = people(rows.stream().map(OpenMapper.Conversation::otherUserId).toList());
        return new Open.Page<>(rows.stream().map(row -> new Open.Conversation(people.get(row.otherUserId()),
                OpenViews.message(new OpenMapper.Message(row.id(), row.senderId(), row.receiverId(), row.content(), row.createTime(), row.via()), me), row.unread())).toList(),
                page, size, mapper.countConversations(me));
    }

    private Map<Long, Open.User> people(Collection<Long> ids) {
        return ids.isEmpty() ? Map.of() : users.getUsersByIds(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(User::getId, user -> OpenViews.user(UserConverter.toSimpleVO(user))));
    }

    public Open.Messages messages(Long other, Long before, int size) {
        Long me = me().getId();
        PrivateChatSession session = sessions.getSession(me, other);
        if (session == null)
            return new Open.Messages(List.of(), false);
        List<OpenMapper.Message> rows = mapper.messages(session.getId(), before == null ? Long.MAX_VALUE : before, size + 1);
        return new Open.Messages(rows.stream().limit(size).map(row -> OpenViews.message(row, me)).toList(), rows.size() > size);
    }

    public void readMessages(Long other) {
        PrivateChatSession session = sessions.getSession(me().getId(), other);
        if (session != null)
            mapper.readMessages(session.getId(), me().getId());
    }

    /** 令牌只能给好友发，防止有人拿它群发。 */
    public Open.Message send(Long to, String content) {
        TokenUser me = me();
        if (me.getId().equals(to))
            throw new Refused("you cannot send messages to yourself");
        User receiver = userValidator.validateUserIdExists(to);
        if (!friends.areFriends(me.getId(), to))
            throw new BusinessException(ResultCodeEnum.NOT_FRIENDS);
        privateMessages.open(me.getId(), to);
        PrivateMessage saved = privateMessages.send(me.getId(), to, content, me.getTokenName());
        privateMessages.deliver(saved);
        did(TokenActionEnum.MESSAGE, to, receiver.getUsername());
        return OpenViews.message(new OpenMapper.Message(saved.getId(), saved.getSenderId(), saved.getReceiverId(), saved.getContent(), saved.getCreateTime(), saved.getVia()), me.getId());
    }

    // —— 文件
    public Open.File upload(MultipartFile file) throws IOException {
        Open.File saved = OpenViews.file(files.save(me().getId(), file));
        did(TokenActionEnum.UPLOAD, null, saved.name());
        return saved;
    }

    private static Open.Upload progress(UploadProgressVO progress) {
        return new Open.Upload(progress.fileKey(), progress.received(), OpenViews.PIECE, progress.file() == null ? null : OpenViews.file(progress.file()));
    }

    public Open.Upload startUpload(OpenRequests.NewUpload wanted) {
        return progress(files.start(me().getId(), wanted.name(), wanted.size()));
    }

    public Open.Upload receive(String key, long offset, InputStream content) throws IOException {
        Open.Upload state = progress(files.receive(me().getId(), key, offset, content));
        if (state.file() != null)
            did(TokenActionEnum.UPLOAD, null, state.file().name());
        return state;
    }

    // —— 通知
    public Open.Page<Open.Notice> notices(boolean onlyUnread, int page, int size) {
        UserNotificationPageVO found = data(onlyUnread ? notifications.getMyUnreadNotification(page, size) : notifications.getAllMyNotification(page, size, false));
        return new Open.Page<>(found.getNotificationList().stream().map(OpenViews::notice).toList(), page, size, found.getTotalRows());
    }

    public void readNotice(Long id) {
        Notification notice = notificationMapper.selectById(id);
        if (notice != null && notice.getType() == NotificationTypeEnum.CONNECT)
            throw new Refused("This one is about a connection to the account. Only the person can mark it as read, on the website");
        data(notifications.readNotification(id));
    }

    public void readAllNotices() {
        notifications.readAllForProgram();
    }

    // —— 给推送和收件箱用：按编号取，看不到的不在结果里
    Map<Long, Open.Notice> noticesByIds(List<Long> ids) {
        if (ids.isEmpty())
            return Map.of();
        List<UserNotificationVO> rows = voBuilder.assembleUserNotificationListVO(
                notificationMapper.selectBatchIds(ids).stream().map(NotificationConverter::toUserNotificationVO).toList(), me().getId());
        Set<Long> readable = postCards.of(rows.stream().map(OpenApi::aboutPost).filter(Objects::nonNull).toList()).keySet();
        Set<Long> blocked = Set.copyOf(community.blockedIds(me().getId()));
        return rows.stream().filter(row -> stillThere(row, readable, blocked)).map(OpenViews::notice).collect(Collectors.toMap(Open.Notice::id, Function.identity()));
    }

    private static Long aboutPost(UserNotificationVO row) {
        return row.getPost() == null ? null : row.getPost().getId();
    }

    /** 说的那个帖子、那条回复删掉了，板块关了，或者那个人拉黑了，就不用再提。管理员给的说明例外，说的常常就是删掉的东西。 */
    private static boolean stillThere(UserNotificationVO row, Set<Long> readable, Set<Long> blocked) {
        if (NotificationTypeEnum.ADMIN.getValue().equals(row.getType()))
            return true;
        boolean gone = row.getEntityType() == EntityTypeEnum.COMMENT && row.getComment() == null
                || (row.getEntityType() == EntityTypeEnum.COMMENT || row.getEntityType() == EntityTypeEnum.POST) && !readable.contains(aboutPost(row));
        // 匿名板块里的人没有编号，不会因为拉黑少一条，不然就知道是谁了
        return !gone && (row.getAuthor() == null || row.getAuthor().getId() == null || !blocked.contains(row.getAuthor().getId()));
    }

    Map<Long, Open.PostItem> postsByIds(List<Long> ids) {
        return postCards.of(ids).values().stream().map(OpenViews::item).collect(Collectors.toMap(Open.PostItem::id, Function.identity()));
    }

    Map<Long, Open.ReplyHit> repliesByRow(List<OpenMapper.Reply> rows) {
        return replySearch.hits(rows.stream().map(row -> {
            Comment comment = new Comment();
            comment.setId(row.id());
            comment.setPostId(row.postId());
            comment.setUserId(row.userId());
            comment.setContent(row.content());
            comment.setCreateTime(row.createTime());
            return comment;
        }).toList()).stream().map(OpenViews::hit).collect(Collectors.toMap(Open.ReplyHit::id, Function.identity()));
    }

    /** 每个人都有。连账号都没了的，和注销的一样显示 */
    Map<Long, Open.User> senders(List<OpenMapper.Message> rows) {
        List<Long> ids = rows.stream().map(OpenMapper.Message::senderId).distinct().toList();
        Map<Long, Open.User> found = people(ids);
        return ids.stream().collect(Collectors.toMap(Function.identity(), id -> found.getOrDefault(id, OpenViews.user(UserConverter.toSimpleVO(null)))));
    }
}
