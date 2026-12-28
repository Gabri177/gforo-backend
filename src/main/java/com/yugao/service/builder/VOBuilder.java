package com.yugao.service.builder;

import java.time.Duration;
import com.yugao.util.concurrent.Remembered;
import com.yugao.mapper.board.BoardMapper;
import com.yugao.vo.post.PlayVO;
import com.yugao.service.business.play.Plays;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.mapper.post.PollMapper;
import com.yugao.domain.comment.Comment;
import com.yugao.converter.CommentConverter;
import com.yugao.converter.DiscussPostConverter;
import com.yugao.converter.PermissionConverter;
import com.yugao.converter.UserConverter;
import com.yugao.domain.board.Board;
import com.yugao.domain.notification.NotificationRead;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.permission.Role;
import com.yugao.domain.report.Report;
import com.yugao.domain.user.User;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.notification.NotificationReadService;
import com.yugao.service.data.permission.*;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.vo.auth.AccessControlVO;
import com.yugao.vo.auth.RoleDetailItemVO;
import com.yugao.vo.board.BoardInfosItemVO;
import com.yugao.vo.comment.SimpleCommentVO;
import com.yugao.vo.notification.UserNotificationVO;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.post.SimpleDiscussPostVO;
import com.yugao.vo.report.ReportInfoVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class VOBuilder {

    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final RoleService roleService;
    private final PermissionService permissionService;
    private final RolePermissionService rolePermissionService;
    private final UserRoleService userRoleService;
    private final BoardPosterService boardPosterService;
    private final PermissionHandler permissionHandler;
    private final LikeService likeService;
    private final UserHandler userHandler;
    private final UserService userService;
    private final NotificationReadService notificationReadService;
    private final PollMapper pollMapper;
    private final BoardMapper boardMapper;
    /** 要把所有帖子和回复数一遍，帖子多了很慢；数字晚几秒没关系 */
    private final Remembered<String, List<BoardMapper.Totals>> boardTotals = new Remembered<>(Duration.ofSeconds(5));
    private final Anonymity anonymity;
    private final Plays plays;


    /** 每个板块有多少帖子和回复、最新的一帖。不管多少个板块都只查这几次。 */
    public List<BoardInfosItemVO> buildBoardInfosItemVOs(List<Board> boards) {
        Map<Long, BoardMapper.Totals> totals = boardTotals.get("all", boardMapper::totals).stream().collect(Collectors.toMap(BoardMapper.Totals::boardId, Function.identity()));
        Map<Long, CurrentPageItemVO> latest = buildCurrentPageItemVOList(discussPostService.getDiscussPostsByIds(
                boards.stream().map(board -> totals.get(board.getId())).filter(Objects::nonNull).map(BoardMapper.Totals::latest).toList()))
                .stream().collect(Collectors.toMap(item -> item.getDiscussPosts().getId(), Function.identity()));
        return boards.stream().map(board -> {
            BoardInfosItemVO item = new BoardInfosItemVO();
            BeanUtils.copyProperties(board, item);
            BoardMapper.Totals total = totals.get(board.getId());
            item.setPostCount(total == null ? 0 : total.posts());
            item.setCommentCount(total == null ? 0 : total.replies());
            item.setLatestPost(total == null ? null : latest.get(total.latest()));
            return item;
        }).toList();
    }

    public CurrentPageItemVO buildCurrentPageItemVO(DiscussPost post) {

        return buildCurrentPageItemVOList(List.of(post)).get(0);
    }

    // 列表页使用：作者、评论数、点赞数都只查一次，避免逐条查询
    public List<CurrentPageItemVO> buildCurrentPageItemVOList(List<DiscussPost> posts) {

        if (posts == null || posts.isEmpty())
            return new ArrayList<>();

        List<Long> postIds = posts.stream().map(DiscussPost::getId).toList();
        Map<Long, User> userMap = userService.getUsersByIds(
                        posts.stream().flatMap(post -> Stream.of(Optional.ofNullable(post.getUserId()), Optional.ofNullable(post.getLastReplyUserId())))
                                .flatMap(Optional::stream).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, Long> commentCounts = commentService.countCommentsGroupByPostId(postIds);
        Map<Long, Integer> likeCounts = likeService.countLikePosts(postIds);
        Set<Long> polls = pollMapper.having(postIds);
        Anonymity.Masks masks = anonymity.of(posts);
        Map<Long, PlayVO> playCards = plays.cards(posts);

        List<CurrentPageItemVO> res = new ArrayList<>(posts.size());
        for (DiscussPost post : posts) {
            CurrentPageItemVO item = new CurrentPageItemVO();
            item.setDiscussPosts(DiscussPostConverter.toSimpleDiscussPostVO(post));
            item.getDiscussPosts().setVia(masks.via(post.getId(), post.getVia()));
            item.setUser(masks.show(post.getId(), post.getUserId(), userMap.get(post.getUserId())));
            item.setCommentCount(commentCounts.getOrDefault(post.getId(), 0L));
            item.setLikeCount(likeCounts.getOrDefault(post.getId(), 0));
            item.setLastReplyUser(post.getLastReplyUserId() == null || !userMap.containsKey(post.getLastReplyUserId())
                    ? null : masks.show(post.getId(), post.getLastReplyUserId(), userMap.get(post.getLastReplyUserId())));
            item.setPoll(polls.contains(post.getId()));
            item.setPlay(playCards.get(post.getId()));
            res.add(item);
        }
        return res;
    }

    public AccessControlVO buildAccessControlVO(Long userId){

        AccessControlVO accessControlVO = new AccessControlVO();
        accessControlVO.setPermissions(permissionHandler.getPermissionCodesByUserId(userId));
        List<Long> roleIds = userRoleService.getRoleIdsByUserId(userId);
        accessControlVO.setRoles(roleService.getRoleNamesByIds(roleIds));
        accessControlVO.setBoardIds(boardPosterService.getBoardIdsByUserId(userId));
        return accessControlVO;
    }

    public RoleDetailItemVO buildRoleDetailItemVO(Role role){
        RoleDetailItemVO roleDetailItemVO = new RoleDetailItemVO();
        roleDetailItemVO.setId(role.getId());
        roleDetailItemVO.setName(role.getName());
        roleDetailItemVO.setDescription(role.getDescription());
        roleDetailItemVO.setStatus(role.getStatus());
        roleDetailItemVO.setCreateTime(role.getCreateTime());
        roleDetailItemVO.setLevel(role.getLevel());
        roleDetailItemVO.setBuildin(role.getBuildin());
        roleDetailItemVO.setPeople(userRoleService.countPeople(role.getId()));
        roleDetailItemVO.setPermissions(
                permissionService.getPermissionsByIds(
                                rolePermissionService.getPermissionIdsByRoleId(role.getId()))
                        .stream()
                        .map(PermissionConverter::toSimplePermissionVO)
                        .collect(Collectors.toList())
        );
        return roleDetailItemVO;
    }

    public List<UserNotificationVO> assembleUserNotificationListVO(List<UserNotificationVO> res, Long userId) {

        // 获取是否已读
        List<Long> readIds = notificationReadService.getByUserId(userId)
                .stream()
                .map(NotificationRead::getNotificationId)
                .toList();
        // 获取作者信息
        List<Long> authorIds = res.stream()
                .map(UserNotificationVO::getSenderId)
                .distinct()
                .toList();
        Map<Long, SimpleUserVO> authorMap = userService.getUsersByIds(authorIds)
                .stream()
                .map(UserConverter::toSimpleVO)
                .collect(Collectors.toMap(SimpleUserVO::getId, Function.identity()));
        // 获取实体信息
        // 获取实体类型是comment的commentId的list
        Map<Long, SimpleCommentVO> commentMap = commentService.findCommentsByIds(
                        res.stream()
                                .filter(notification -> notification.getEntityType() == EntityTypeEnum.COMMENT)
                                .map(UserNotificationVO::getEntityId)
                                .distinct()
                                .toList()
                )
                .stream()
                .map(CommentConverter::toSimpleCommentVO)
                .collect(Collectors.toMap(SimpleCommentVO::getId, Function.identity()));

        // 获取实体类型是post的postId的list

        // 1）通知中直接是帖子的 entityId
        List<Long> postIdsFromNotification = res.stream()
                .filter(notification -> notification.getEntityType() == EntityTypeEnum.POST)
                .map(UserNotificationVO::getEntityId)
                .toList();
        // 2）评论中关联的 postId
        List<Long> postIdsFromComments = commentMap.values().stream()
                .map(SimpleCommentVO::getPostId)
                .toList();
        // 合并并去重
        Set<Long> allPostIds = Stream.concat(postIdsFromNotification.stream(), postIdsFromComments.stream())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<DiscussPost> postsInvolved = discussPostService.getDiscussPostsByIds(new ArrayList<>(allPostIds));
        // 帖子或回复删掉以后，也不能因此露出是谁
        Map<Long, Long> postOfComment = commentService.postIdsOf(res.stream()
                .filter(notification -> notification.getEntityType() == EntityTypeEnum.COMMENT)
                .map(UserNotificationVO::getEntityId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Anonymity.Masks masks = anonymity.ofIds(Stream.concat(postIdsFromNotification.stream(), postOfComment.values().stream()).toList());
        Map<Long, SimpleDiscussPostVO> postMap = postsInvolved
                .stream()
                .map(DiscussPostConverter::toSimpleDiscussPostVO)
                .collect(Collectors.toMap(SimpleDiscussPostVO::getId, Function.identity()));
        // 装配已读以及作者信息
        res.forEach(notification -> {
            notification.setIsRead(readIds.contains(notification.getId()));
            notification.setAuthor(authorMap.get(notification.getSenderId()));
            if (notification.getEntityType() == EntityTypeEnum.COMMENT) {
                notification.setComment(commentMap.get(notification.getEntityId()));
                notification.setPost(postMap.get(
                        Optional.ofNullable(commentMap.get(notification.getEntityId()))
                                .map(SimpleCommentVO::getPostId)
                                .orElse(null)
                        )
                );
            } else if (notification.getEntityType() == EntityTypeEnum.POST) {
                notification.setPost(postMap.get(notification.getEntityId()));
            }
            // 匿名板块里的事，收到通知的人也不能知道是谁
            boolean onComment = notification.getEntityType() == EntityTypeEnum.COMMENT;
            Long about = onComment ? postOfComment.get(notification.getEntityId()) : notification.getEntityId();
            if ((onComment || notification.getEntityType() == EntityTypeEnum.POST) && masks.hides(about)) {
                notification.setAuthor(masks.alias(about, notification.getSenderId()));
                notification.setSenderId(null);
            }
        });
        return res;
    }

    public List<ReportInfoVO> assembleReportInfoVOList(List<Report> reports) {
        if (reports == null || reports.isEmpty()) {
            return Collections.emptyList();
        }

        // 获取帖子和评论信息

        Set<Long> commentIds = reports.stream()
                .filter(report -> report.getTargetType() == EntityTypeEnum.COMMENT)
                .map(Report::getTargetId)
                .collect(Collectors.toSet());

        List<Comment> comments = commentService.findCommentsByIds(new ArrayList<>(commentIds));
        Map<Long, SimpleCommentVO> commentMap = comments
                .stream()
                .map(CommentConverter::toSimpleCommentVO)
                .collect(Collectors.toMap(SimpleCommentVO::getId, Function.identity()));

        Set<Long> postIds = reports.stream()
                .filter(report -> report.getTargetType() == EntityTypeEnum.POST)
                .map(Report::getTargetId)
                .collect(Collectors.toSet());

        Set<Long> postIdsFromComments = commentMap.values().stream()
                .map(SimpleCommentVO::getPostId)
                .collect(Collectors.toSet());

        Set<Long> allPostIds = new HashSet<>(postIds);
        allPostIds.addAll(postIdsFromComments);

        List<DiscussPost> posts = discussPostService.getDiscussPostsByIds(new ArrayList<>(allPostIds));
        Map<Long, SimpleDiscussPostVO> postMap = posts
                .stream()
                .map(DiscussPostConverter::toSimpleDiscussPostVO)
                .collect(Collectors.toMap(SimpleDiscussPostVO::getId, Function.identity()));

        // 举报的人，和写了被举报内容的人
        Map<Long, Long> commentAuthors = comments.stream().collect(Collectors.toMap(Comment::getId, Comment::getUserId));
        Map<Long, Long> postAuthors = posts.stream().collect(Collectors.toMap(DiscussPost::getId, DiscussPost::getUserId));
        Set<Long> userIds = reports.stream().map(Report::getReporterId).collect(Collectors.toSet());
        userIds.addAll(commentAuthors.values());
        userIds.addAll(postAuthors.values());
        reports.stream().map(Report::getTargetUserId).filter(Objects::nonNull).forEach(userIds::add);
        Map<Long, SimpleUserVO> userMap = userService.getUsersByIds(new ArrayList<>(userIds))
                .stream()
                .map(UserConverter::toSimpleVO)
                .collect(Collectors.toMap(SimpleUserVO::getId, Function.identity()));

        Map<Long, Long> postOfComment = commentService.postIdsOf(commentIds);
        Anonymity.Masks masks = anonymity.ofIds(Stream.concat(postIds.stream(), postOfComment.values().stream()).toList());
        // 构建举报信息列表
        return reports.stream()
                .map(report -> {
            ReportInfoVO reportInfoVO = new ReportInfoVO();
            reportInfoVO.setId(report.getId());
            reportInfoVO.setReporterInfo(userMap.get(report.getReporterId()));
            reportInfoVO.setEntityType(report.getTargetType());
            reportInfoVO.setReason(report.getReason());
            reportInfoVO.setStatus(report.getStatus());
            reportInfoVO.setHandleNote(report.getHandleNote());
            reportInfoVO.setCreateTime(report.getCreateTime());
            if (report.getTargetType() == EntityTypeEnum.MESSAGE) {
                reportInfoVO.setMessage(report.getSnapshot());
                reportInfoVO.setAuthor(userMap.get(report.getTargetUserId()));
                return reportInfoVO;
            }
            Map<Long, Long> authors = report.getTargetType() == EntityTypeEnum.COMMENT ? commentAuthors : postAuthors;
            reportInfoVO.setAuthor(userMap.get(authors.get(report.getTargetId())));
            if (report.getTargetType() == EntityTypeEnum.COMMENT){
                SimpleCommentVO comment = commentMap.get(report.getTargetId());
                reportInfoVO.setComment(comment);
                // 回复可能已经删掉了
                reportInfoVO.setPost(comment == null ? null : postMap.get(comment.getPostId()));
            } else {
                reportInfoVO.setPost(postMap.get(report.getTargetId()));
            }
            // 帖子删掉以后也照样遮着，真要看是谁，走 /admin/reveal
            Long about = report.getTargetType() == EntityTypeEnum.COMMENT ? postOfComment.get(report.getTargetId()) : report.getTargetId();
            if (masks.hides(about))
                reportInfoVO.setAuthor(masks.alias(about, authors.get(report.getTargetId())));
            reportInfoVO.setCreateTime(report.getCreateTime());
            return reportInfoVO;
        })
                .collect(Collectors.toList());
    }


}
