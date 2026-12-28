package com.yugao.service.business.moderation;

import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.play.Plays;
import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.comment.CommentMapper;
import com.yugao.mapper.post.DiscussPostMapper;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.moderation.DeletedPageVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 管理员删掉的帖子和回复，删错了从这里恢复。能删的人就能恢复；作者自己删的不在这里。 */
@Service
@RequiredArgsConstructor
public class RecycleBin {

    private static final String POST = "post:delete", COMMENT = "comment:delete";

    private final DiscussPostMapper postMapper;
    private final CommentMapper commentMapper;
    private final DiscussPostService postService;
    private final CommentService commentService;
    private final UserService userService;
    private final BoardRights rights;
    private final PermissionHandler permissionHandler;
    private final BrickReward brickReward;
    private final EventHandler eventHandler;
    private final ModerationNotifier notifier;
    private final Anonymity anonymity;
    private final Plays plays;

    /** @param boardId 0 是自己管的所有板块 */
    public DeletedPageVO posts(Long boardId, int page, int size) {
        List<Long> boards = visible(POST, boardId);
        if (boards != null && boards.isEmpty())
            return new DeletedPageVO(0, List.of());
        List<DiscussPost> posts = postMapper.deleted(boards, (long) (page - 1) * size, size);
        Lookup lookup = new Lookup(posts.stream().flatMap(post -> Stream.of(post.getUserId(), post.getDeleteBy())), posts.stream().map(DiscussPost::getDeleteBy));
        Anonymity.Masks masks = anonymity.of(posts);
        return new DeletedPageVO(postMapper.countDeleted(boards), posts.stream().map(post -> {
            DeletedPageVO.Item item = new DeletedPageVO.Item();
            item.setId(post.getId());
            item.setTitle(post.getTitle());
            item.setContent(post.getContent());
            item.setPostId(post.getId());
            item.setBoardId(post.getBoardId());
            item.setCreateTime(post.getCreateTime());
            item.setDeleteTime(post.getDeleteTime());
            item.setAuthor(masks.hides(post.getId()) ? masks.alias(post.getId(), post.getUserId()) : lookup.user(post.getUserId()));
            item.setDeletedBy(lookup.user(post.getDeleteBy()));
            item.setBlockedBy(lookup.higher.contains(post.getDeleteBy()) ? "RANK" : null);
            return item;
        }).toList());
    }

    public DeletedPageVO replies(Long boardId, int page, int size) {
        List<Long> boards = visible(COMMENT, boardId);
        if (boards != null && boards.isEmpty())
            return new DeletedPageVO(0, List.of());
        List<Comment> comments = commentMapper.deleted(boards, (long) (page - 1) * size, size);
        Lookup lookup = new Lookup(comments.stream().flatMap(comment -> Stream.of(comment.getUserId(), comment.getDeleteBy())), comments.stream().map(Comment::getDeleteBy));
        Map<Long, DiscussPost> posts = comments.isEmpty() ? Map.of() : postMapper.selectBatchIds(comments.stream().map(Comment::getPostId).distinct().toList())
                .stream().collect(Collectors.toMap(DiscussPost::getId, Function.identity()));
        List<Long> floorIds = comments.stream().filter(RecycleBin::isInsideFloor).map(Comment::getEntityId).distinct().toList();
        Set<Long> floors = commentService.findCommentsByIds(floorIds).stream().map(Comment::getId).collect(Collectors.toSet());
        Anonymity.Masks masks = anonymity.of(posts.values());
        return new DeletedPageVO(commentMapper.countDeleted(boards), comments.stream().map(comment -> {
            DiscussPost post = posts.get(comment.getPostId());
            DeletedPageVO.Item item = new DeletedPageVO.Item();
            item.setId(comment.getId());
            item.setTitle(post.getTitle());
            item.setContent(comment.getContent());
            item.setPostId(post.getId());
            item.setBoardId(post.getBoardId());
            item.setCreateTime(comment.getCreateTime());
            item.setDeleteTime(comment.getDeleteTime());
            item.setAuthor(masks.hides(post.getId()) ? masks.alias(post.getId(), comment.getUserId()) : lookup.user(comment.getUserId()));
            item.setDeletedBy(lookup.user(comment.getDeleteBy()));
            item.setBlockedBy(lookup.higher.contains(comment.getDeleteBy()) ? "RANK" : post.getStatus() == StatusEnum.DELETED ? "POST"
                    : isInsideFloor(comment) && !floors.contains(comment.getEntityId()) ? "FLOOR" : null);
            return item;
        }).toList());
    }

    public void restorePost(Long id) {
        DiscussPost post = postMapper.selectById(id);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        AdminNote.about(post);
        checkMayRestore(POST, post.getBoardId(), post.getDeleteTime(), post.getDeleteBy());
        // 两个人同时点恢复，只有一个算数，不会还两次
        if (!postService.restore(id))
            throw new BusinessException(ResultCodeEnum.NOT_DELETED);
        post.setStatus(StatusEnum.NORMAL);
        post.setDeleteTime(null);
        post.setDeleteBy(null);
        brickReward.postRestored(id);
        plays.restored(post);
        eventHandler.handleExpChange(post.getUserId(), EntityTypeEnum.POST, id, 3);
        notifier.send(post.getUserId(), "POST_RESTORED", Map.of("postId", id, "text", Objects.toString(post.getTitle(), "")));
    }

    public void restoreReply(Long id) {
        Comment comment = commentService.findCommentById(id);
        DiscussPost post = comment == null ? null : postMapper.selectById(comment.getPostId());
        if (post == null)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        AdminNote.about(comment);
        checkMayRestore(COMMENT, post.getBoardId(), comment.getDeleteTime(), comment.getDeleteBy());
        // 帖子或者它回复的那一层还没恢复，恢复了也没人看得到
        if (post.getStatus() == StatusEnum.DELETED)
            throw new BusinessException(ResultCodeEnum.RESTORE_POST_FIRST);
        if (isInsideFloor(comment) && commentService.findCommentsByIds(List.of(comment.getEntityId())).isEmpty())
            throw new BusinessException(ResultCodeEnum.RESTORE_FLOOR_FIRST);
        if (!commentService.restore(id))
            throw new BusinessException(ResultCodeEnum.NOT_DELETED);
        brickReward.commentRestored(id);
        eventHandler.handleExpChange(comment.getUserId(), EntityTypeEnum.COMMENT, id, 1);
        String text = comment.getContent();
        notifier.send(comment.getUserId(), "COMMENT_RESTORED", Map.of("postId", post.getId(), "commentId", id, "text", text.substring(0, Math.min(text.length(), 200))));
    }

    /** 级别更高的人删的，只有同级或更高的人能恢复 */
    private void checkMayRestore(String action, Long boardId, Date deleteTime, Long deleteBy) {
        if (!rights.may(action, boardId))
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        if (deleteTime == null)
            throw new BusinessException(ResultCodeEnum.NOT_DELETED);
        if (isHigher(deleteBy))
            throw new BusinessException(ResultCodeEnum.DELETED_BY_HIGHER);
    }

    /** 数字越小级别越高 */
    private boolean isHigher(Long userId) {
        return permissionHandler.getUserRoleLevel(userId) < SecurityUtils.getUserLevel();
    }

    private static boolean isInsideFloor(Comment comment) {
        return comment.getEntityType() == CommentEntityTypeEnum.POST_COMMENT_FLOOR;
    }

    private List<Long> visible(String action, Long boardId) {
        List<Long> mine = rights.boards(action);
        if (boardId == 0L)
            return mine;
        if (mine != null && !mine.contains(boardId))
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        return List.of(boardId);
    }

    /** 一页里要用到的人，一次查完 */
    private final class Lookup {
        private final Map<Long, User> users;
        private final Set<Long> higher;

        private Lookup(Stream<Long> people, Stream<Long> deleters) {
            List<Long> ids = people.filter(Objects::nonNull).distinct().toList();
            users = ids.isEmpty() ? Map.of() : userService.getUsersByIds(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
            higher = deleters.distinct().filter(RecycleBin.this::isHigher).collect(Collectors.toSet());
        }

        private SimpleUserVO user(Long id) {
            return UserConverter.toSimpleVO(users.get(id));
        }
    }
}
