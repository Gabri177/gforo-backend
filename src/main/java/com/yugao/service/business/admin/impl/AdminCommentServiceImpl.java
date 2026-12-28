package com.yugao.service.business.admin.impl;

import com.yugao.enums.StatusEnum;
import com.yugao.service.business.moderation.BoardRights;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.vo.comment.CommentHitsVO;
import com.yugao.service.business.search.CommentSearchService;
import com.yugao.mapper.comment.CommentMapper;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.admin.AdminCommentService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminCommentServiceImpl implements AdminCommentService {

    private final CommentService commentService;
    private final DiscussPostService discussPostService;
    private final BoardRights rights;
    private final EventHandler eventHandler;
    private final BrickReward brickReward;
    private final CommentMapper commentMapper;
    private final CommentSearchService commentSearch;

    @Override
    public ResponseEntity<ResultFormat> getCommentList(Long boardId, int page, int size) {
        // 版主只看自己管的板块，0 就是自己管的全部
        List<Long> mine = rights.boards("comment:info");
        if (boardId != 0L && mine != null && !mine.contains(boardId))
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        List<Long> boards = boardId == 0L ? mine : List.of(boardId);
        CommentHitsVO vo = new CommentHitsVO();
        boolean none = boards != null && boards.isEmpty();
        vo.setTotalRows(none ? 0L : commentMapper.countLatest(boards));
        vo.setHits(none ? List.of() : commentSearch.hits(commentMapper.latest(boards, (long) (page - 1) * size, size)));
        return ResultResponse.success(vo);
    }

    @Override
    public ResponseEntity<ResultFormat> deleteComment(Long commentId) {
        Comment comment = commentService.findCommentById(commentId);
        DiscussPost post = comment == null || comment.getStatus() == StatusEnum.DELETED ? null : discussPostService.getDiscussPostById(comment.getPostId());
        if (post == null)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        if (!rights.may("comment:delete", post.getBoardId()))
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        AdminNote.about(comment);
        if (!commentService.deleteByAdmin(commentId, SecurityUtils.mustGetLoginUserId()))
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        brickReward.commentDeleted(commentId);
        eventHandler.handleExpChange(comment.getUserId(), EntityTypeEnum.COMMENT, commentId, -1);
        // 通知用户评论被删除事件
        eventHandler.notifyDelete(comment.getUserId(), Comment.class, comment);
        return ResultResponse.success(null);
    }
}
