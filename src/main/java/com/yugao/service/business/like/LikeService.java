package com.yugao.service.business.like;

import java.util.List;
import java.util.Map;
import com.yugao.result.ResultFormat;
import org.springframework.http.ResponseEntity;

public interface LikeService {

    ResponseEntity<ResultFormat> likePost(Long postId);

    ResponseEntity<ResultFormat> likeComment(Long commentId);

    Integer countLikePost(Long postId);

    // 一次查出多个帖子的点赞数
    Map<Long, Integer> countLikePosts(List<Long> postIds);

    Integer countLikeComment(Long commentId);

    Integer countUserGetLikes(Long userId);

    Boolean checkLikePost(Long postId);

    Boolean checkLikeComment(Long commentId);
}
