package com.yugao.service.business.play.bounty;

import com.yugao.domain.play.PostBounty;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.BountyStatusEnum;
import com.yugao.enums.BrickReasonEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.BountyMapper;
import com.yugao.mapper.play.BountyMapper.Answer;
import com.yugao.mapper.post.DiscussPostMapper;
import com.yugao.service.business.brick.BrickService;
import com.yugao.service.business.like.LikeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 悬赏的砖。押上、给出去、退回来，每一步都先锁住悬赏那一行，再动账户，两样在同一个事务里，
 * 所以砖不会多出来，也不会不见。这里只管砖，通知由 {@link BountyPlay} 在事务做完以后发。
 */
@Service
@RequiredArgsConstructor
public class Bounties {

    private final BountyMapper mapper;
    private final DiscussPostMapper postMapper;
    private final BrickService bricks;
    private final LikeService likes;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void open(DiscussPost post, int amount, int days) {
        PostBounty bounty = new PostBounty();
        bounty.setPostId(post.getId());
        bounty.setUserId(post.getUserId());
        bounty.setAmount(amount);
        bounty.setStatus(BountyStatusEnum.OPEN);
        bounty.setDeadline(Date.from(Instant.now().plus(Duration.ofDays(days))));
        bounty.setRound(0);
        bounty.setPicked(false);
        mapper.insert(bounty);
        hold(bounty, post);
    }

    /** 楼主挑了一条。@return 已经给出去的悬赏 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PostBounty accept(Long postId, Long commentId) {
        PostBounty bounty = mapper.lock(postId);
        DiscussPost post = postMapper.selectById(postId);
        // 等锁的时候可能已经给了别人，或者帖子被删了，砖已经退了
        if (bounty == null || bounty.getStatus() != BountyStatusEnum.OPEN || isDeleted(post))
            throw new BusinessException(ResultCodeEnum.BOUNTY_CLOSED);
        List<Answer> found = mapper.answers(postId, bounty.getUserId(), commentId);
        if (found.isEmpty())
            throw new BusinessException(ResultCodeEnum.BOUNTY_CANNOT_WIN);
        return pay(bounty, post, found.get(0), true);
    }

    /**
     * 该了结就了结：到期了，给获赞最多的那条，没有别人回复就退；帖子被管理员删了，退；
     * 楼主自己删的和到期一样，免得看完回答就删帖把砖拿回去。
     * 每次都重新看帖子现在怎么样，所以晚一点来、来几遍都一样。@return 这次没有了结是 null
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PostBounty settle(Long postId) {
        PostBounty bounty = mapper.lock(postId);
        if (bounty == null || bounty.getStatus() != BountyStatusEnum.OPEN)
            return null;
        DiscussPost post = postMapper.selectById(postId);
        // 管理员删自己的帖子，也算自己删的
        if (isDeleted(post) && (post == null || (post.getDeleteBy() != null && !post.getDeleteBy().equals(bounty.getUserId()))))
            return giveBack(bounty, post, BountyStatusEnum.WITHDRAWN);
        if (!isDeleted(post) && bounty.getDeadline().after(new Date()))
            return null;
        List<Answer> answers = mapper.answers(postId, bounty.getUserId(), null);
        return answers.isEmpty() ? giveBack(bounty, post, BountyStatusEnum.RETURNED) : pay(bounty, post, mostLiked(answers), false);
    }

    /** 帖子恢复了，再把砖押上，删掉的那段时间补回来。楼主的砖已经不够了，就算退掉了。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reopen(DiscussPost post) {
        PostBounty bounty = mapper.lock(post.getId());
        if (bounty == null || bounty.getStatus() != BountyStatusEnum.WITHDRAWN)
            return;
        if (!bricks.has(bounty.getUserId(), bounty.getAmount())) {
            bounty.setStatus(BountyStatusEnum.RETURNED);
            mapper.updateById(bounty);
            return;
        }
        Duration away = Duration.between(bounty.getFinishTime().toInstant(), Instant.now());
        bounty.setDeadline(Date.from(bounty.getDeadline().toInstant().plus(away)));
        bounty.setStatus(BountyStatusEnum.OPEN);
        bounty.setRound(bounty.getRound() + 1);
        mapper.updateById(bounty);
        hold(bounty, post);
    }

    private void hold(PostBounty bounty, DiscussPost post) {
        if (!bricks.move(bounty.getUserId(), -bounty.getAmount(), BrickReasonEnum.BOUNTY, "bounty:" + key(bounty), post.getId(), post.getTitle()))
            throw new BusinessException(ResultCodeEnum.BOUNTY_CLOSED);
    }

    private PostBounty pay(PostBounty bounty, DiscussPost post, Answer answer, boolean picked) {
        bounty.setCommentId(answer.id());
        bounty.setWinnerId(answer.userId());
        bounty.setPicked(picked);
        return finish(bounty, post, BountyStatusEnum.PAID, answer.userId(), BrickReasonEnum.BOUNTY_WON);
    }

    private PostBounty giveBack(PostBounty bounty, DiscussPost post, BountyStatusEnum status) {
        return finish(bounty, post, status, bounty.getUserId(), BrickReasonEnum.BOUNTY_BACK);
    }

    private PostBounty finish(PostBounty bounty, DiscussPost post, BountyStatusEnum status, Long to, BrickReasonEnum reason) {
        bounty.setStatus(status);
        bounty.setFinishTime(new Date());
        mapper.updateById(bounty);
        // 给出去和退回来用同一个键：押一次，最多只有一次去处
        if (!bricks.move(to, bounty.getAmount(), reason, "bounty-end:" + key(bounty), bounty.getPostId(), post == null ? null : post.getTitle()))
            throw new BusinessException(ResultCodeEnum.BOUNTY_CLOSED);
        return bounty;
    }

    /** 赞一样多时给先回答的 */
    private Answer mostLiked(List<Answer> answers) {
        Map<Long, Integer> counts = likes.countLikeComments(answers.stream().map(Answer::id).toList());
        Answer best = answers.get(0);
        for (Answer answer : answers)
            if (counts.getOrDefault(answer.id(), 0) > counts.getOrDefault(best.id(), 0))
                best = answer;
        return best;
    }

    private static String key(PostBounty bounty) {
        return bounty.getPostId() + ":" + bounty.getRound();
    }

    private static boolean isDeleted(DiscussPost post) {
        return post == null || post.getStatus() == StatusEnum.DELETED;
    }
}
