package com.yugao.service.data.comment;

import java.util.Collection;
import com.yugao.mapper.comment.CommentMapper;
import com.yugao.domain.comment.Comment;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface CommentService {

    Long getCommentCountByUserId(Long userId);

    Long getCommentCountByPostId(Long postId);

    // 一次查出多个帖子的评论数，没有评论的帖子不在结果里
    Map<Long, Long> countCommentsGroupByPostId(List<Long> postIds);

    Long getCommentCountByPostIds(List<Long> postIds);

    List<Comment> getCommentListByUserId(Long userId, Integer currentPage, Integer pageSize, Boolean isAsc);

    List<Comment> getCommentListByPostId(Long postId, Long currentPage, Integer pageSize, Boolean isAsc);

    List<Comment> getCommentListByPostId(Long postId);

    List<Comment> findCommentsToPostFloor(Long postId);

    List<Comment> findCommentsByIds(List<Long> commentIds);

    /** 这些回复各在哪个帖子里，删掉的也算。 */
    Map<Long, Long> postIdsOf(Collection<Long> commentIds);

    /** 某个人在帖子里盖的楼，number 是这一层在整个帖子里是第几层 */
    List<CommentMapper.FloorNumber> floorsOf(Long postId, Long userId, long from, int size, boolean isAsc);

    long countFloorsOf(Long postId, Long userId);

    /** 这几层楼里的回复，一次查完 */
    List<Comment> findCommentsInFloors(List<Long> floorIds);

    List<Comment> findCommentsToPost(Long postId, Long current, Integer limit, Boolean isAsc);

    List<Comment> findCommentListOfComment(Long EntityId);

    List<Comment> findCommentListByPostIds(List<Long> postIds,
                                           Long current,
                                           Integer limit,
                                           Boolean isAsc);

    Boolean addComment(Comment comment);

    /** 已经删掉的返回 false，免得经验和砖扣两次 */
    Boolean deleteComment(Long commentId);

    /** 管理员删的，记下是谁删的，以后可以恢复 */
    boolean deleteByAdmin(Long commentId, Long adminId);

    /** 恢复管理员删掉的。已经恢复了，或者是作者自己删的，返回 false */
    boolean restore(Long commentId);

    List<Comment> findCommentListOfUser(Long userId, Long current, Integer limit);

    Comment findCommentById(Long commentId);

    Boolean updateContent(Long id, String content);

    Boolean updateComment(Comment comment);

    Integer getTodayCommentCount();

    Double getMonthGrowthRate();

    Map<Long, Comment> getCommentMapCacheByUserId(Long userId);

    Integer selectCountByCreateTime(LocalDateTime start, LocalDateTime end);

}

