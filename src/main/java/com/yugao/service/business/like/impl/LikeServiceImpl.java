package com.yugao.service.business.like.impl;

import com.yugao.service.business.anonymous.Anonymity;
import java.util.HashSet;
import java.util.Set;
import com.yugao.service.business.brick.BrickReward;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.*;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.business.town.LikePulse;
import com.yugao.service.handler.EventHandler;
import com.yugao.util.security.SecurityUtils;
import com.yugao.service.limiter.Limits;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LikeServiceImpl implements LikeService {

    private final RedisService redisService;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final EventHandler eventHandler;
    private final Anonymity anonymity;
    private final BrickReward brickReward;
    private final Limits limits;
    private final TitleBusinessService titleBusinessService;
    private final LikePulse likePulse;

    private void incrPostLike(Long postId){
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(postId, LikeTypeEnum.POST);
        redisService.increment(key, 1);
    }

    private void decrPostLike(Long postId){
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(postId, LikeTypeEnum.POST);
        redisService.increment(key, -1);
    }

    private void incrCommentLike(Long commentId){
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(commentId, LikeTypeEnum.COMMENT);
        redisService.increment(key, 1);
    }

    private void decrCommentLike(Long commentId){
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(commentId, LikeTypeEnum.COMMENT);
        redisService.increment(key, -1);
    }

    private void incrUserLike(Long userId){
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(userId, LikeTypeEnum.USER);
        redisService.increment(key, 1);
    }

    private void decrUserLike(Long userId){
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(userId, LikeTypeEnum.USER);
        redisService.increment(key, -1);
    }

    /**
     * 没赞过就赞上，赞过就取消。是哪一种由 Redis 一步定下来：先看有没有、再去改的话，
     * 同一个人同时点几次会全算上，能给自己刷赞，悬赏到期时还会因此把砖给错人。
     * @return true 是刚赞上，false 是刚取消，null 是撞上了自己的另一次点击，什么都没变
     */
    private Boolean flip(String key) {
        if (redisService.remove(key))
            return false;
        return redisService.setIfAbsent(key, BooleanEnum.TRUE.getValue()) ? true : null;
    }

    /** 写的人收到的赞和经验，别人看得到。匿名板块里不算，不然点一下就知道是谁写的。 */
    private void credit(Long writer, Long postId, boolean liked, EntityTypeEnum type, Long id) {
        if (anonymity.hides(postId))
            return;
        String what = type == EntityTypeEnum.POST ? "帖子" : "评论";
        if (liked) {
            incrUserLike(writer);
            titleBusinessService.addExp(writer, 1, "被点赞" + what, type, id);
        } else {
            decrUserLike(writer);
            titleBusinessService.subtractExp(writer, 1, "被取消点赞" + what, type, id);
        }
    }

    @Override
    public ResponseEntity<ResultFormat> likePost(Long postId) {
        Long userId = SecurityUtils.mustGetLoginUserId();
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        Boolean liked = flip(RedisKeyConstants.buildLikeKeyWithUserId(userId, LikeTypeEnum.POST, postId));
        if (liked == null)
            return ResultResponse.success(null);
        if (liked) incrPostLike(postId);
        else decrPostLike(postId);
        credit(post.getUserId(), postId, liked, EntityTypeEnum.POST, postId);
        if (liked) {
            if (limits.firstLike(userId, "post", postId))
                eventHandler.notifyLike(post.getUserId(), postId, true);
            brickReward.postLiked(post, userId);
            likePulse.liked();
        }
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> likeComment(Long commentId) {
        Long userId = SecurityUtils.mustGetLoginUserId();
        Comment comment = commentService.findCommentById(commentId);
        if (comment == null || comment.getStatus() == StatusEnum.DELETED)
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        if (discussPostService.getDiscussPostById(comment.getPostId()) == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        Boolean liked = flip(RedisKeyConstants.buildLikeKeyWithUserId(userId, LikeTypeEnum.COMMENT, commentId));
        if (liked == null)
            return ResultResponse.success(null);
        if (liked) incrCommentLike(commentId);
        else decrCommentLike(commentId);
        credit(comment.getUserId(), comment.getPostId(), liked, EntityTypeEnum.COMMENT, commentId);
        if (liked) {
            if (limits.firstLike(userId, "comment", commentId))
                eventHandler.notifyLike(comment.getUserId(), commentId, false);
            brickReward.commentLiked(comment, userId);
            likePulse.liked();
        }
        return ResultResponse.success(null);
    }

    @Override
    public Integer countLikePost(Long postId) {
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(postId, LikeTypeEnum.POST);
        if (!redisService.hasKey(key))
            return 0;
        return Integer.parseInt(redisService.get(key));
    }

    @Override
    public Map<Long, Integer> countLikePosts(List<Long> postIds) {
        return counts(postIds, LikeTypeEnum.POST);
    }

    @Override
    public Map<Long, Integer> countLikeComments(List<Long> commentIds) {
        return counts(commentIds, LikeTypeEnum.COMMENT);
    }

    private Map<Long, Integer> counts(List<Long> ids, LikeTypeEnum type) {
        if (ids == null || ids.isEmpty())
            return Collections.emptyMap();
        List<String> values = redisService.multiGet(ids.stream().map(id -> RedisKeyConstants.buildLikeKeyWithTargetId(id, type)).toList());
        Map<Long, Integer> res = new HashMap<>();
        for (int i = 0; i < ids.size() && i < values.size(); i++)
            res.put(ids.get(i), values.get(i) == null ? 0 : Integer.parseInt(values.get(i)));
        return res;
    }

    @Override
    public Set<Long> likedComments(List<Long> commentIds) {
        Long me = SecurityUtils.getLoginUserId();
        if (me == null || commentIds.isEmpty())
            return Set.of();
        List<String> values = redisService.multiGet(commentIds.stream().map(id -> RedisKeyConstants.buildLikeKeyWithUserId(me, LikeTypeEnum.COMMENT, id)).toList());
        Set<Long> liked = new HashSet<>();
        for (int i = 0; i < commentIds.size() && i < values.size(); i++)
            if (values.get(i) != null && BooleanEnum.getBooleanEnum(values.get(i)) == BooleanEnum.TRUE)
                liked.add(commentIds.get(i));
        return liked;
    }

    @Override
    public Integer countLikeComment(Long commentId) {
        String key = RedisKeyConstants.buildLikeKeyWithTargetId(commentId, LikeTypeEnum.COMMENT);
        if (!redisService.hasKey(key))
            return 0;
        return Integer.parseInt(redisService.get(key));
    }

    @Override
    public Integer countUserGetLikes(Long userId) {

        String key = RedisKeyConstants.buildLikeKeyWithTargetId(userId, LikeTypeEnum.USER);
        if (!redisService.hasKey(key))
            return 0;
        return Integer.parseInt(redisService.get(key));
    }

    @Override
    public Boolean checkLikePost(Long postId) {
        /**
         * 注意 因为我们post是白名单 所以在filter中检查了是否携带cookie 如果没有 则这里一定全是null
         */
        Long userId = SecurityUtils.getLoginUserId();
        if (postId == null)
            return false;
        String key = RedisKeyConstants.buildLikeKeyWithUserId(userId, LikeTypeEnum.POST, postId);
        if (!redisService.hasKey(key))
            return false;
        BooleanEnum val = BooleanEnum.getBooleanEnum(redisService.get(key));
        return val == BooleanEnum.TRUE;
    }

    @Override
    public Boolean checkLikeComment(Long commentId) {
        /**
         * 注意 因为我们post是白名单 所以在filter中检查了是否携带cookie 如果没有 则这里一定全是null
         */
        Long userId = SecurityUtils.getLoginUserId();
        if (commentId == null)
            return false;
        String key = RedisKeyConstants.buildLikeKeyWithUserId(userId, LikeTypeEnum.COMMENT, commentId);
        if (!redisService.hasKey(key))
            return false;
        BooleanEnum val = BooleanEnum.getBooleanEnum(redisService.get(key));
        return val == BooleanEnum.TRUE;
    }
}
