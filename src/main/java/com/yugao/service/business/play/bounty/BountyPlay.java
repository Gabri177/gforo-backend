package com.yugao.service.business.play.bounty;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.play.PostBounty;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.BountyStatusEnum;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.BountyMapper;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.business.brick.BrickService;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.play.PostPlay;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.util.content.Snippet;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.vo.play.BountyVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 悬赏：楼主押上砖，采纳谁的回答，砖就归谁。要写明砖给了谁，所以匿名板块里不能用。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BountyPlay implements PostPlay {

    public static final int LEAST = 5;
    static final Set<Integer> DAYS = Set.of(3, 7, 14);

    private final Bounties bounties;
    private final BountyMapper mapper;
    private final BrickService bricks;
    private final DiscussPostService posts;
    private final CommentService comments;
    private final UserService users;
    private final CommunityMapper community;
    private final PlayNotifier notifier;

    @Override
    public PlayKindEnum kind() {
        return PlayKindEnum.BOUNTY;
    }

    @Override
    public boolean anonymous() {
        return false;
    }

    @Override
    public void check(JsonNode setting, Long userId) {
        int amount = setting.path("amount").asInt();
        if (!setting.path("amount").isIntegralNumber() || amount < LEAST)
            throw new BusinessException(ResultCodeEnum.BOUNTY_TOO_SMALL);
        if (!DAYS.contains(setting.path("days").asInt()))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        if (!bricks.has(userId, amount))
            throw new BusinessException(ResultCodeEnum.BRICKS_NOT_ENOUGH);
    }

    @Override
    public void create(DiscussPost post, JsonNode setting) {
        DeadlockRetry.run(() -> bounties.open(post, setting.path("amount").asInt(), setting.path("days").asInt()));
    }

    @Override
    public BountyVO view(DiscussPost post, Long me) {
        PostBounty bounty = mapper.selectById(post.getId());
        if (bounty == null)
            return null;
        Comment comment = bounty.getCommentId() == null ? null : comments.findCommentById(bounty.getCommentId());
        if (comment != null && comment.getStatus() == StatusEnum.DELETED)
            comment = null;
        // 我拉黑了的人，回复是收起来的，这里也不能把内容露出来
        boolean blocked = comment != null && me != null && community.hasBlocked(me, bounty.getWinnerId());
        return new BountyVO(bounty.getAmount(), bounty.getStatus(), bounty.getDeadline(), comment == null ? null : comment.getId(),
                bounty.getWinnerId() == null ? null : UserConverter.toSimpleVO(users.getUserById(bounty.getWinnerId())),
                comment == null || blocked ? null : Snippet.of(comment.getContent()), Boolean.TRUE.equals(bounty.getPicked()),
                bounty.getStatus() == BountyStatusEnum.OPEN ? mapper.countAnswers(post.getId(), bounty.getUserId()) : 0);
    }

    @Override
    public Map<Long, BountyVO.Card> cards(List<DiscussPost> posts) {
        return mapper.selectBatchIds(posts.stream().map(DiscussPost::getId).toList()).stream()
                .collect(Collectors.toMap(PostBounty::getPostId, bounty -> new BountyVO.Card(bounty.getAmount(), bounty.getStatus())));
    }

    /** 采纳。帖子锁了、板块封存了也可以，不然砖就一直押着。 */
    public BountyVO accept(Long postId, Long commentId, Long me) {
        DiscussPost post = posts.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (!me.equals(post.getUserId()))
            throw new BusinessException(ResultCodeEnum.BOUNTY_NOT_YOURS);
        PostBounty paid = DeadlockRetry.call(() -> bounties.accept(postId, commentId));
        quietly(postId, () -> tellWinner(paid, post, false));
        return view(post, me);
    }

    @Override
    public void deleted(DiscussPost post, boolean byAdmin) {
        settle(post.getId());
    }

    @Override
    public void restored(DiscussPost post) {
        DeadlockRetry.run(() -> bounties.reopen(post));
    }

    /** 几台后端同时来也没关系，只有一台会拿到结果。 */
    void settleDue() {
        for (Long postId : mapper.due(new Date()))
            quietly(postId, () -> settle(postId));
    }

    private void settle(Long postId) {
        PostBounty done = DeadlockRetry.call(() -> bounties.settle(postId));
        if (done == null)
            return;
        DiscussPost post = posts.getDiscussPostById(postId);
        if (done.getStatus() == BountyStatusEnum.PAID) {
            tellWinner(done, post, post == null);
            tell(done, done.getUserId(), "BOUNTY_SETTLED", post, post == null);
        } else {
            tell(done, done.getUserId(), "BOUNTY_BACK", post, post == null);
        }
    }

    private void tellWinner(PostBounty bounty, DiscussPost post, boolean gone) {
        tell(bounty, bounty.getWinnerId(), "BOUNTY_WON", post, gone);
    }

    /** gone 是帖子已经不在了，点开通知就去看砖 */
    private void tell(PostBounty bounty, Long to, String title, DiscussPost post, boolean gone) {
        Map<String, Object> content = new HashMap<>();
        content.put("amount", bounty.getAmount());
        content.put("picked", Boolean.TRUE.equals(bounty.getPicked()));
        content.put("gone", gone);
        content.put("title", post == null ? "" : Objects.toString(post.getTitle(), ""));
        notifier.send(bounty.getUserId(), to, title, content, bounty.getPostId(), bounty.getCommentId());
    }

    /** 砖已经给到了，通知没发出去也不能说采纳失败 */
    private static void quietly(Long postId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("The bounty of post {} did not finish", postId, e);
        }
    }
}
