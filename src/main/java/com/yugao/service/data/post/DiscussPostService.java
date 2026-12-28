package com.yugao.service.data.post;

import java.util.Collection;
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


    Long getDiscussPostRows(Long userId, Long boardId);


    List<Long> getDiscussPostIdsByBoardId(Long boardId);

    DiscussPost getLatestDiscussPostByBoardId(Long boardId);

    int addDiscussPost(DiscussPost discussPost);

    DiscussPost getDiscussPostById(Long id);

    int updateType(Long id, int type);

    int updateStatus(Long id, StatusEnum status);

    int updateScore(Long id, double score);

    /** 已经删掉的返回 false，免得经验和砖扣两次 */
    /** 一个人发的帖子，不算 without 这些板块里的 */
    List<DiscussPost> getPostsOf(Long userId, Collection<Long> without, int page, int size);

    long countPostsOf(Long userId, Collection<Long> without);

    /** 这个板块一共有过多少帖子，删掉的也算 */
    long countAllInBoard(Long boardId);

    Boolean deleteDiscussPost(Long id);

    /** 管理员删的，记下是谁删的，以后可以恢复 */
    boolean deleteByAdmin(Long id, Long adminId);

    /** 恢复管理员删掉的。已经恢复了，或者是作者自己删的，返回 false */
    boolean restore(Long id);

    void setLocked(Long id, boolean locked);

    Boolean updateDiscussPost(DiscussPost discussPost);

    Long getDiscussPostCount();

    Integer getTodayDiscussPostCount();

    Double getMonthGrowthRate();

    Integer selectCountByCreateTime(LocalDateTime startTime, LocalDateTime endTime);


}
