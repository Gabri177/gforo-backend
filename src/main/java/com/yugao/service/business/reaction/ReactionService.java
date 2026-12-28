package com.yugao.service.business.reaction;

import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.reaction.ReactionMapper;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.limiter.Limits;
import com.yugao.util.db.DeadlockRetry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 表情回应。只是表个态，不加经验也不给砖，那些归点赞。 */
@Service
@RequiredArgsConstructor
public class ReactionService {

    private static final long MAIN_FLOOR = 0;

    private final ReactionMapper mapper;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final EventHandler eventHandler;
    private final Limits limits;

    public List<ReactionMapper.Total> of(Long postId, Long me) {
        return mapper.totals(postId, me);
    }

    /** kind 是 null 就是收回 */
    public void toPost(Long me, Long postId, ReactionKindEnum kind) {
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (save(me, postId, MAIN_FLOOR, kind) && limits.firstLike(me, "reaction-post", postId))
            eventHandler.notifyReaction(post.getUserId(), EntityTypeEnum.POST, postId, kind);
    }

    public void toComment(Long me, Long commentId, ReactionKindEnum kind) {
        Comment comment = commentService.findCommentById(commentId);
        if (comment == null || comment.getStatus() == StatusEnum.DELETED || discussPostService.getDiscussPostById(comment.getPostId()) == null)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        if (save(me, comment.getPostId(), commentId, kind) && limits.firstLike(me, "reaction-comment", commentId))
            eventHandler.notifyReaction(comment.getUserId(), EntityTypeEnum.COMMENT, commentId, kind);
    }

    /** @return 是不是刚加上的。换一个不算，不再打扰对方 */
    private boolean save(Long me, Long postId, Long commentId, ReactionKindEnum kind) {
        if (kind == null) {
            mapper.remove(postId, commentId, me);
            return false;
        }
        return DeadlockRetry.call(() -> mapper.put(postId, commentId, me, kind)) == 1;
    }
}
