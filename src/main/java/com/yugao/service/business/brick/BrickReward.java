package com.yugao.service.business.brick;

import com.yugao.util.db.DeadlockRetry;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.BrickReasonEnum;
import com.yugao.service.data.post.DiscussPostService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 发帖、回复、被赞后给砖。给砖出错只记日志，不能让发帖跟着失败。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BrickReward {

    private final BrickService brickService;
    private final DiscussPostService discussPostService;

    public void posted(DiscussPost post) {
        quietly(() -> brickService.earn(post.getUserId(), BrickReasonEnum.POST, postKey(post.getId()), post.getId(), post.getTitle()));
    }

    public void replied(Comment comment) {
        quietly(() -> brickService.earn(comment.getUserId(), BrickReasonEnum.REPLY, commentKey(comment.getId()),
                comment.getPostId(), titleOf(comment.getPostId())));
    }

    /** 同一个人对同一条内容只算一次，取消再点也不会多给 */
    public void postLiked(DiscussPost post, Long likerId) {
        if (!likerId.equals(post.getUserId()))
            quietly(() -> brickService.earn(post.getUserId(), BrickReasonEnum.LIKED, "like:" + postKey(post.getId()) + ":" + likerId,
                    post.getId(), post.getTitle()));
    }

    public void commentLiked(Comment comment, Long likerId) {
        if (!likerId.equals(comment.getUserId()))
            quietly(() -> brickService.earn(comment.getUserId(), BrickReasonEnum.LIKED, "like:" + commentKey(comment.getId()) + ":" + likerId,
                    comment.getPostId(), titleOf(comment.getPostId())));
    }

    public void postDeleted(Long postId) {
        quietly(() -> brickService.takeBack(postKey(postId)));
    }

    public void commentDeleted(Long commentId) {
        quietly(() -> brickService.takeBack(commentKey(commentId)));
    }

    public void postRestored(Long postId) {
        quietly(() -> brickService.giveBack(postKey(postId)));
    }

    public void commentRestored(Long commentId) {
        quietly(() -> brickService.giveBack(commentKey(commentId)));
    }

    private static String postKey(Long id) {
        return "post:" + id;
    }

    private static String commentKey(Long id) {
        return "comment:" + id;
    }

    private String titleOf(Long postId) {
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        return post == null ? null : post.getTitle();
    }

    private void quietly(Runnable reward) {
        try {
            DeadlockRetry.run(reward);
        } catch (RuntimeException e) {
            log.error("Failed to update bricks", e);
        }
    }
}
