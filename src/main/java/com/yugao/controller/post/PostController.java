package com.yugao.controller.post;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import com.yugao.service.handler.PostStream;
import com.yugao.dto.comment.CommonContentDTO;
import com.yugao.dto.post.NewDiscussPostDTO;
import com.yugao.result.ResultFormat;
import com.yugao.service.business.post.PostService;
import com.yugao.validation.ValidationGroups;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/post")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final PostStream postStream;

    @GetMapping("/search")
    public ResponseEntity<ResultFormat> searchPost(
            @RequestParam String keyword,
            @RequestParam (defaultValue = "1", name = "currentPage", required = false) Integer currentPage,
            @RequestParam (defaultValue = "10", name = "pageSize", required = false) Integer pageSize
            ) {
        return postService.searchPost(keyword, currentPage, pageSize);
    }

    @GetMapping("/detail/{postId}")
    public ResponseEntity<ResultFormat> getPostDetail(
            @PathVariable Long postId,
            @RequestParam (defaultValue = "1", name = "currentPage", required = false) Long currentPage,
            @RequestParam (defaultValue = "10", name = "pageSize", required = false) Integer pageSize,
            @RequestParam (defaultValue = "true", name = "isAsc", required = false) Boolean isAsc
            ) {
//        System.out.println("getPostDetail: " + postId + " " + currentPage + " " + pageSize + " " + isAsc);
        return postService.getPostDetail(postId, currentPage, pageSize, isAsc);
    }

    @GetMapping("/cards")
    public ResponseEntity<ResultFormat> getPostsByIds(@RequestParam List<Long> ids) {
        return postService.getPostsByIds(ids);
    }

    @GetMapping("/board/{boardId}")
    public ResponseEntity<ResultFormat> getPostsInBoard(
            @PathVariable("boardId") Long boardId,
            @RequestParam(defaultValue = "1", name = "currentPage", required = false) Integer currentPage,
            @RequestParam(defaultValue = "10", name = "pageSize", required = false) Integer pageSize,
            @RequestParam(defaultValue = "0", name = "orderMode", required = false) Integer orderMode
            ) {
//        System.out.println("getPostsInBoard: " + boardId + " " + currentPage + " " + pageSize + " " + orderMode);
        return postService.getPosts(0L, boardId, currentPage, pageSize, orderMode);
    }

    // 首页帖子流 orderMode 0: 最新 1: 点赞最多
    @GetMapping("/feed")
    public ResponseEntity<ResultFormat> getFeed(
            @RequestParam(defaultValue = "1", name = "currentPage", required = false) Integer currentPage,
            @RequestParam(defaultValue = "20", name = "pageSize", required = false) Integer pageSize,
            @RequestParam(defaultValue = "0", name = "orderMode", required = false) Integer orderMode
    ) {
        return postService.getFeed(currentPage, pageSize, orderMode);
    }

    // 有新帖或帖子被删时推过来（SSE）。连接太多时返回 503，过一会儿再连
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamPosts() {
        SseEmitter emitter = postStream.join();
        return emitter == null
                ? ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build()
                : ResponseEntity.ok().header("X-Accel-Buffering", "no").cacheControl(CacheControl.noStore()).body(emitter);
    }

    @GetMapping("/ranking/top-liked")
    public ResponseEntity<ResultFormat> getTopLikedPosts(
            @RequestParam(defaultValue = "10", name = "limit", required = false) Integer limit
    ) {
        return postService.getTopLikedPosts(limit);
    }

    @PreAuthorize("hasAnyAuthority('post:publish')")
    @PostMapping("/publish")
    public ResponseEntity<ResultFormat> publishPost(
            @Validated @RequestBody NewDiscussPostDTO newDiscussPostDTO) {
        System.out.println("publishPost: " + newDiscussPostDTO);
        return postService.publishPost(newDiscussPostDTO);
    }

    @PreAuthorize("hasAnyAuthority('post:delete:own')")
    @DeleteMapping("/{postId}")
    public ResponseEntity<ResultFormat> deletePost(@PathVariable Long postId) {
        System.out.println("deletePost: " + postId);
        return postService.deletePost(postId);
    }

    @PreAuthorize("hasAnyAuthority('post:update:own')")
    @PutMapping("/update")
    public ResponseEntity<ResultFormat> updatePost(
            @Validated({ValidationGroups.Post.class})
            @RequestBody CommonContentDTO commonContentDTO
            ){
        System.out.println("updatePost: " + commonContentDTO);
        return postService.updatePost(commonContentDTO);
    }

    @PreAuthorize("hasAnyAuthority('post:change-type:board', 'post:change-type:any')")
    @PutMapping("/change-type/{postId}/{type}")
    public ResponseEntity<ResultFormat> changePostType(
            @PathVariable Long postId,
            @PathVariable Integer type
            ){
        System.out.println("changePostType: " + postId + " " + type);
        return postService.changePostType(postId, type);
    }
}
