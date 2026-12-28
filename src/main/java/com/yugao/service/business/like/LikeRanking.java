package com.yugao.service.business.like;

import com.yugao.domain.post.DiscussPost;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.util.concurrent.Remembered;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** 所有帖子按点赞数排好，一分钟算一次。 */
@Component
@RequiredArgsConstructor
public class LikeRanking {

    private final DiscussPostService discussPostService;
    private final LikeService likeService;
    private final Remembered<List<Long>, List<Long>> ranking = new Remembered<>(Duration.ofMinutes(1));

    /** 帖子的编号，赞多的在前，一样多的新的在前。只读编号和时间，不读正文。 */
    public List<Long> top(List<Long> boards) {
        return ranking.get(boards, () -> count(boards));
    }

    private List<Long> count(List<Long> boards) {
        List<DiscussPost> posts = discussPostService.listVisiblePostIds(boards);
        Map<Long, Integer> likes = likeService.countLikePosts(posts.stream().map(DiscussPost::getId).toList());
        return posts.stream()
                .sorted(Comparator.comparing((DiscussPost post) -> likes.getOrDefault(post.getId(), 0), Comparator.reverseOrder())
                        .thenComparing(DiscussPost::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(DiscussPost::getId).toList();
    }
}
