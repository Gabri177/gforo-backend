package com.yugao.service.business.comment.impl;

import com.yugao.util.content.QuoteCheck;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.service.business.egg.FloorEggs;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.service.business.watching.Watching;
import com.yugao.service.business.play.Plays;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.moderation.MuteService;
import java.util.Comparator;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.service.business.community.ReplyNotifier;
import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.limiter.Limits;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.converter.CommentConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.dto.comment.CommentToCommentDTO;
import com.yugao.dto.comment.CommentToPostDTO;
import com.yugao.dto.comment.CommonContentDTO;
import com.yugao.enums.*;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.comment.CommentBusinessService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.validator.CommentValidator;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.comment.CommentLocationVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CommentBusinessServiceImpl implements CommentBusinessService {

    private final CommentService commentService;
    private final CommentValidator commentValidator;
    private final EventHandler eventHandler;
    private final BrickReward brickReward;
    private final DiscussPostService discussPostService;
    private final ContentGuard contentGuard;
    private final MuteService muteService;
    private final Limits limits;
    private final ReplyNotifier replyNotifier;
    private final TopicService topicService;
    private final Anonymity anonymity;
    private final Plays plays;
    private final AutoBadges autoBadges;
    private final FloorEggs floorEggs;
    private final Watching watching;

    @Override
    public ResponseEntity<ResultFormat> addCommentToPost(CommentToPostDTO commentToPostDTO) {

        Comment newComment = CommentConverter.toPostDTOtoComment(commentToPostDTO, SecurityUtils.mustGetLoginUserId());
        commentValidator.check(newComment);
        return add(newComment, discussPostService.getDiscussPostById(newComment.getEntityId()).getUserId());
    }

    @Override
    public ResponseEntity<ResultFormat> addCommentToComment(CommentToCommentDTO commentToCommentDTO) {

        Comment newComment = CommentConverter.toCommentDTOtoComment(commentToCommentDTO, SecurityUtils.mustGetLoginUserId());
        commentValidator.check(newComment);
        // 属于哪个帖子、在回谁、该通知谁，都按数据库里的来，不听请求里写的。
        // 让人自己填在回谁，就能拿一个个人名去试，从代号看出匿名板块里是谁写的
        if (commentToCommentDTO.getReplyToId() != null)
            newComment.setTargetId(repliedTo(commentToCommentDTO.getReplyToId(), newComment));
        Long to = newComment.getTargetId();
        if (newComment.getEntityType() == CommentEntityTypeEnum.POST_COMMENT_FLOOR) {
            Comment floor = commentService.findCommentById(newComment.getEntityId());
            newComment.setPostId(floor.getPostId());
            to = to == 0 ? floor.getUserId() : to;
        } else {
            newComment.setPostId(newComment.getEntityId());
            to = to == 0 ? discussPostService.getDiscussPostById(newComment.getEntityId()).getUserId() : to;
        }
        newComment.setQuote(quoted(commentToCommentDTO.getQuote(), newComment));
        return add(newComment, to);
    }

    /** 在回同一层楼里的哪一条，换成是谁写的。匿名板块里前端不知道对方是谁，只能说是哪一条。 */
    private Long repliedTo(Long replyId, Comment reply) {
        Comment target = commentService.findCommentById(replyId);
        if (target == null || target.getStatus() == StatusEnum.DELETED || target.getEntityType() != reply.getEntityType() || !target.getEntityId().equals(reply.getEntityId()))
            throw new BusinessException(ResultCodeEnum.COMMENT_TARGET_NOT_FOUND);
        return target.getUserId();
    }

    /** 段评引的那一句，要真的在原文里，不能替别人编话。 */
    private String quoted(String quote, Comment reply) {
        if (quote == null || quote.isBlank())
            return null;
        String source = reply.getEntityType() == CommentEntityTypeEnum.POST_COMMENT_FLOOR
                ? commentService.findCommentById(reply.getEntityId()).getContent() : discussPostService.getDiscussPostById(reply.getEntityId()).getContent();
        if (!QuoteCheck.in(source, quote))
            throw new BusinessException(ResultCodeEnum.QUOTE_NOT_FOUND);
        return quote.strip();
    }

    private ResponseEntity<ResultFormat> add(Comment comment, Long to) {
        String where = comment.getEntityType() + ":" + comment.getEntityId() + ":" + comment.getTargetId();
        muteService.check(comment.getUserId());
        contentGuard.words(comment.getContent());
        DiscussPost post = discussPostService.getDiscussPostById(comment.getPostId());
        plays.checkReply(post, comment.getUserId());
        limits.reply(comment.getUserId(), where, comment.getContent());
        try {
            commentService.addComment(comment);
        } catch (RuntimeException e) {
            limits.forgetReply(comment.getUserId(), where, comment.getContent());
            throw e;
        }
        anonymity.join(comment.getPostId(), comment.getUserId());
        topicService.saved(comment);
        brickReward.replied(comment);
        autoBadges.check(comment.getUserId(), TitleConditionTypeEnum.COMMENT_COUNT);
        floorEggs.replied(comment);
        plays.replied(post, comment);
        watching.replied(comment);
        // 发送经验变动事件
        eventHandler.handleExpChange(comment.getUserId(), EntityTypeEnum.COMMENT, comment.getId(), 1);
        // 通知被回复的人，再通知被 @ 的人和收藏了帖子的人
        eventHandler.notifyComment(to, comment);
        replyNotifier.replied(comment, to);
        return ResultResponse.success(comment.getId());
    }

    @Override
    public ResponseEntity<ResultFormat> deleteComment(Long commentId) {

        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        Comment comment = commentService.findCommentById(commentId);
        if (comment == null)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        if (!comment.getUserId().equals(currentUserId))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        if (!commentService.deleteComment(commentId))
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        brickReward.commentDeleted(commentId);

        // 发送经验变动事件
        eventHandler.handleExpChange(currentUserId, EntityTypeEnum.COMMENT, commentId, -1);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> updateComment(CommonContentDTO commonContentDTO) {

        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        Comment comment = commentService.findCommentById(commonContentDTO.getId());
        if (comment == null || comment.getStatus() == StatusEnum.DELETED)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        if (!comment.getUserId().equals(currentUserId))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        muteService.check(currentUserId);
        contentGuard.words(commonContentDTO.getContent());
        String before = comment.getContent();
        comment.setContent(commonContentDTO.getContent());
        commentService.updateContent(comment.getId(), comment.getContent());
        topicService.saved(comment);
        replyNotifier.edited(before, comment.getContent(), currentUserId, EntityTypeEnum.COMMENT, comment.getId());
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> getCommentLocation(Long commentId) {
        /**
         * 这里我们默认了页面大小是10
         * 后面可以增加参数进行修改
         * 此外这里是基于新评论是数据库自增 所以当并发情况下可能存在问题
         * 最好按照时间进行比较排序
         * 这个后面修改 是counts 的 filter 的逻辑比较问题 应该用 Date 而不是 id
         */
        // TODO: 此外这里是基于新评论是数据库自增 所以当并发情况下可能存在问题 最好按照时间进行比较排序
        CommentLocationVO commentLocationVO = new CommentLocationVO();
        commentLocationVO.setIsPostFloor(false);
        Comment curComment = commentValidator.checkId(commentId);
        if (curComment.getEntityType() == CommentEntityTypeEnum.POST_COMMENT_FLOOR ||
                curComment.getEntityType() == CommentEntityTypeEnum.POST_FLOOR)
            commentLocationVO.setTargetId(commentId);
        else
            commentLocationVO.setTargetId(0L);
        if (curComment.getEntityType() == CommentEntityTypeEnum.POST_FLOOR){
            commentLocationVO.setPage(1L);
            commentLocationVO.setEntityId(curComment.getPostId());
            commentLocationVO.setIsPostFloor(true);
            return ResultResponse.success(commentLocationVO);
        }
        List<Comment> cts = commentService.getCommentListByPostId(curComment.getPostId());
        Map<Long, Comment> commentMap = cts.stream()
                .collect(Collectors.toMap(Comment::getId, Function.identity()));
        while (curComment.getEntityType() != CommentEntityTypeEnum.POST){
            if (commentMap.get(curComment.getEntityId()) == null){
                commentLocationVO.setPage(1L);
                commentLocationVO.setEntityId(curComment.getPostId());
                commentLocationVO.setIsPostFloor(true);
                return ResultResponse.success(commentLocationVO);
            }
            curComment = commentMap.get(curComment.getEntityId());

        }
        commentLocationVO.setEntityId(curComment.getId());
        // 和列表一样按时间、再按编号排，数一数这一层前面有几层
        Comparator<Comment> order = Comparator.comparing(Comment::getCreateTime).thenComparing(Comment::getId);
        Comment floor = curComment;
        long counts = cts.stream()
                .filter(cmt -> cmt.getEntityType() == CommentEntityTypeEnum.POST && order.compare(cmt, floor) < 0)
                .count() + 1;
        commentLocationVO.setPage((long) Math.ceil(counts / 10.0));
        return ResultResponse.success(commentLocationVO);
    }
}
