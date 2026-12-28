package com.yugao.service.business.play;

import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.moderation.BoardRights;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.validator.BoardGate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 玩法自己的按钮都先过这里。投票、打卡和给帖子投票一样，只要帖子还在；要写字、要入队的，和回复一样严。 */
@Component
@RequiredArgsConstructor
public class PlayGate {

    private final DiscussPostService discussPostService;
    private final BoardGate boardGate;
    private final BoardRights rights;
    private final MuteService muteService;

    public DiscussPost see(Long postId, PlayKindEnum kind) {
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null || post.getPlay() != kind)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        return post;
    }

    /** 帖子没锁，板块没封存。能锁它的人自己不受影响，和回复时一样。 */
    public DiscussPost enter(Long postId, PlayKindEnum kind) {
        DiscussPost post = see(postId, kind);
        if (Boolean.TRUE.equals(post.getLocked()) && !rights.may("post:lock", post.getBoardId()))
            throw new BusinessException(ResultCodeEnum.POST_LOCKED);
        boardGate.checkOpen(post.getBoardId());
        return post;
    }

    /** 还要写字，所以不能在禁言。 */
    public DiscussPost speak(Long postId, PlayKindEnum kind, Long userId) {
        muteService.check(userId);
        return enter(postId, kind);
    }
}
