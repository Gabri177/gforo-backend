package com.yugao.service.business.admin.impl;

import com.yugao.service.business.play.Plays;
import java.util.Objects;
import java.util.Map;
import com.yugao.service.business.moderation.ModerationNotifier;
import com.yugao.service.business.moderation.BoardRights;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.admin.AdminPostService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PostStream;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
public class AdminPostServiceImpl implements AdminPostService {

    private final DiscussPostService discussPostService;
    private final BoardRights rights;
    private final ModerationNotifier notifier;
    private final EventHandler eventHandler;
    private final BrickReward brickReward;
    private final PostStream postStream;
    private final Plays plays;

    @Override
    public ResponseEntity<ResultFormat> deletePost(Long postId) {
        DiscussPost post = mustGet(postId, "post:delete");
        if (!discussPostService.deleteByAdmin(postId, SecurityUtils.mustGetLoginUserId()))
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        brickReward.postDeleted(postId);
        plays.deleted(post, true);
        postStream.deleted(postId);
        // 通知用户帖子被删除事件
        eventHandler.notifyDelete(post.getUserId(), DiscussPost.class, post);
        // 扣除用户经验值
        eventHandler.handleExpChange(post.getUserId(), EntityTypeEnum.POST, postId, -3);
        return ResultResponse.success(null);
    }

    @Override
    public void setLocked(Long postId, boolean locked) {
        DiscussPost post = mustGet(postId, "post:lock");
        if (Boolean.TRUE.equals(post.getLocked()) == locked) {
            AdminNote.skip();
            return;
        }
        discussPostService.setLocked(postId, locked);
        if (locked)
            notifier.send(post.getUserId(), "POST_LOCKED", Map.of("postId", postId, "text", Objects.toString(post.getTitle(), "")));
    }

    private DiscussPost mustGet(Long postId, String action) {
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (!rights.may(action, post.getBoardId()))
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        AdminNote.about(post);
        return post;
    }
}
