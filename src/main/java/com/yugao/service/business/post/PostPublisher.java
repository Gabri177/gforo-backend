package com.yugao.service.business.post;

import com.yugao.domain.board.Board;
import com.yugao.converter.DiscussPostConverter;
import com.yugao.domain.post.DiscussPost;
import com.yugao.dto.post.NewDiscussPostDTO;
import com.yugao.dto.post.NewPollDTO;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.post.PollService;
import com.yugao.service.business.community.ReplyNotifier;
import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.play.Plays;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PostStream;
import com.yugao.service.validator.BoardGate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 把写好的内容变成帖子。自己发、时间胶囊到期打开，走的都是这里。 */
@Component
@RequiredArgsConstructor
public class PostPublisher {

    private final DiscussPostService discussPostService;
    private final PollService pollService;
    private final ContentGuard contentGuard;
    private final BoardGate boardGate;
    private final Plays plays;
    private final Anonymity anonymity;
    private final TopicService topicService;
    private final ReplyNotifier replyNotifier;
    private final EventHandler eventHandler;
    private final BrickReward brickReward;
    private final AutoBadges autoBadges;
    private final PostStream postStream;

    /** 内容能不能发。禁言和发得太快，由调用的地方自己查。 */
    public void check(NewDiscussPostDTO dto, Long userId) {
        Board board = boardGate.checkOpen(dto.getBoardId());
        NewPollDTO poll = dto.getPoll();
        PollService.check(poll);
        if (poll != null)
            contentGuard.words(poll.getOptions().toArray(String[]::new));
        contentGuard.words(dto.getTitle(), dto.getContent());
        plays.check(dto.getPlay(), userId, Boolean.TRUE.equals(board.getAnonymous()));
    }

    /** @param writtenTime 时间胶囊当初是什么时候写的，平常发帖是 null */
    public DiscussPost publish(NewDiscussPostDTO dto, Long userId, Date writtenTime) {
        DiscussPost post = DiscussPostConverter.toDiscussPost(dto, userId);
        post.setWrittenTime(writtenTime);
        if (dto.getPlay() != null)
            post.setPlay(dto.getPlay().getKind());
        try {
            discussPostService.addDiscussPost(post);
            anonymity.join(post.getId(), userId);
            if (dto.getPoll() != null)
                pollService.create(post.getId(), dto.getPoll());
            plays.create(post, dto.getPlay());
        } catch (RuntimeException e) {
            if (post.getId() != null)
                discussPostService.deleteDiscussPost(post.getId());
            throw e;
        }
        topicService.saved(post);
        replyNotifier.posted(post);
        eventHandler.handleExpChange(userId, EntityTypeEnum.POST, post.getId(), 3);
        brickReward.posted(post);
        autoBadges.check(userId, TitleConditionTypeEnum.POST_COUNT);
        // 告诉正在看列表的人
        postStream.created(post);
        return post;
    }
}
