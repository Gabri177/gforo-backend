package com.yugao.service.validator;

import com.yugao.service.business.moderation.BoardRights;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CommentValidator {

    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final BoardRights rights;
    private final BoardGate boardGate;

    public Comment checkId(Long commentId){

        Comment comment = commentService.findCommentById(commentId);
        if (comment == null)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        return comment;
    }

    /** 帖子要还在，也没有锁。能锁它的人自己还可以回复，方便说明为什么锁。 */
    private void checkOpen(Long postId) {
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (Boolean.TRUE.equals(post.getLocked()) && !rights.may("post:lock", post.getBoardId()))
            throw new BusinessException(ResultCodeEnum.POST_LOCKED);
        boardGate.checkOpen(post.getBoardId());
    }

    public void check(Comment comment) {

        Long entityId = comment.getEntityId();
        CommentEntityTypeEnum entityType = comment.getEntityType();

        if (entityType == CommentEntityTypeEnum.POST || entityType == CommentEntityTypeEnum.POST_FLOOR) {
            checkOpen(entityId);
        } else if (entityType == CommentEntityTypeEnum.POST_COMMENT_FLOOR) {
            Comment curComment = commentService.findCommentById(entityId);
            // 楼层或帖子刚被删掉时要报错，不然提示发表成功，内容却谁也看不到
            if (curComment == null || curComment.getStatus() == StatusEnum.DELETED){
                throw new BusinessException(ResultCodeEnum.COMMENT_ENTITY_NOT_FOUND);
            }
            checkOpen(curComment.getPostId());
        } else {
            throw new BusinessException(ResultCodeEnum.COMMENT_TYPE_UNKNOWN);
        }
    }
}
