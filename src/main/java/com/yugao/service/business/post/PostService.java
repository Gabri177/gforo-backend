package com.yugao.service.business.post;

import com.yugao.dto.comment.CommonContentDTO;
import com.yugao.dto.post.NewDiscussPostDTO;
import com.yugao.result.ResultFormat;
import org.springframework.http.ResponseEntity;

import java.util.List;

public interface PostService {

    ResponseEntity<ResultFormat> getPostDetail(Long postId, Long currentPage, Integer pageSize, Boolean isAsc, Boolean onlyAuthor);

    ResponseEntity<ResultFormat> publishPost(NewDiscussPostDTO newDiscussPostDTO);

    ResponseEntity<ResultFormat> deletePost(Long postId);

    ResponseEntity<ResultFormat> updatePost(CommonContentDTO commonContentDTO);

    ResponseEntity<ResultFormat> getPosts(Long userId, Long boardId, Integer currentPage, Integer pageSize, Integer orderMode);

    ResponseEntity<ResultFormat> getTopLikedPosts(Integer limit);

    // 所有正常板块的帖子流 orderMode 0: 最新 1: 点赞最多
    ResponseEntity<ResultFormat> getFeed(Integer currentPage, Integer pageSize, Integer orderMode);

    // 正文里引用到的帖子，按编号取。看不到的不在结果里
    ResponseEntity<ResultFormat> getPostsByIds(List<Long> ids);

    ResponseEntity<ResultFormat> changePostType(Long postId, Integer type);

    ResponseEntity<ResultFormat> searchPost(String keyword, Integer currentPage, Integer pageSize);
}
