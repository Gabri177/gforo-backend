package com.yugao.service.data.post;

import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.StatusEnum;

import java.time.LocalDateTime;
import java.util.List;


public interface DiscussPostService {

    List<DiscussPost> getDiscussPosts(Long userId, Long boardId, int current, int limit, int orderMode);

    List<DiscussPost> getDiscussPostsByIds(List<Long> ids);

    // 只取 id 和发布时间，用于计算榜单
    List<DiscussPost> listVisiblePostIds(List<Long> boardIds);

    List<DiscussPost> getFeedPosts(List<Long> boardIds, int current, int limit, boolean byReply);

    Long countFeedPosts(List<Long> boardIds);

    List<DiscussPost> searchDiscussPosts(String keyword, int current, int limit);

    Long getDiscussPostRows(Long userId, Long boardId);

    Long countSearchDiscussPosts(String keyword);

    List<Long> getDiscussPostIdsByBoardId(Long boardId);

    DiscussPost getLatestDiscussPostByBoardId(Long boardId);

    int addDiscussPost(DiscussPost discussPost);

    DiscussPost getDiscussPostById(Long id);

    int updateType(Long id, int type);

    int updateStatus(Long id, StatusEnum status);

    int updateScore(Long id, double score);

    Boolean deleteDiscussPost(Long id);

    Boolean updateDiscussPost(DiscussPost discussPost);

    Long getDiscussPostCount();

    Integer getTodayDiscussPostCount();

    Double getMonthGrowthRate();

    Integer selectCountByCreateTime(LocalDateTime startTime, LocalDateTime endTime);


}
