package com.yugao.controller.moderation;

import com.yugao.aspect.Logged;
import com.yugao.dto.moderation.MuteDTO;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.admin.AdminPostService;
import com.yugao.service.business.admin.AdminUserService;
import com.yugao.service.business.moderation.AdminLogService;
import com.yugao.service.business.moderation.RecycleBin;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/** 操作记录、回收站、禁言和锁帖。 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class ModerationController {

    private static final int PAGE_MAX = 50;

    private final AdminLogService logs;
    private final RecycleBin recycleBin;
    private final AdminUserService adminUserService;
    private final AdminPostService adminPostService;

    @PreAuthorize("hasAuthority('log:info:any')")
    @GetMapping("/log")
    public ResponseEntity<ResultFormat> getLogs(
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) AdminActionEnum.Kind kind,
            @RequestParam(required = false) Long actorId
    ) {
        return ResultResponse.success(logs.page(Math.max(currentPage, 1), size(pageSize), kind, actorId));
    }

    @PreAuthorize("hasAnyAuthority('post:delete:board', 'post:delete:any')")
    @GetMapping("/deleted/posts")
    public ResponseEntity<ResultFormat> getDeletedPosts(
            @RequestParam(defaultValue = "0") Long boardId,
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "10") int pageSize
    ) {
        return ResultResponse.success(recycleBin.posts(boardId, Math.max(currentPage, 1), size(pageSize)));
    }

    @PreAuthorize("hasAnyAuthority('comment:delete:board', 'comment:delete:any')")
    @GetMapping("/deleted/comments")
    public ResponseEntity<ResultFormat> getDeletedComments(
            @RequestParam(defaultValue = "0") Long boardId,
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "10") int pageSize
    ) {
        return ResultResponse.success(recycleBin.replies(boardId, Math.max(currentPage, 1), size(pageSize)));
    }

    @Logged(AdminActionEnum.POST_RESTORE)
    @PreAuthorize("hasAnyAuthority('post:delete:board', 'post:delete:any')")
    @PutMapping("/post/restore/{postId}")
    public ResponseEntity<ResultFormat> restorePost(@PathVariable Long postId) {
        recycleBin.restorePost(postId);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.COMMENT_RESTORE)
    @PreAuthorize("hasAnyAuthority('comment:delete:board', 'comment:delete:any')")
    @PutMapping("/comment/restore/{commentId}")
    public ResponseEntity<ResultFormat> restoreComment(@PathVariable Long commentId) {
        recycleBin.restoreReply(commentId);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.USER_MUTE)
    @PreAuthorize("hasAuthority('user:mute:any')")
    @PutMapping("/user/mute/{userId}")
    public ResponseEntity<ResultFormat> mute(@PathVariable Long userId, @Validated @RequestBody MuteDTO dto) {
        return ResultResponse.success(adminUserService.mute(userId, dto));
    }

    @Logged(AdminActionEnum.USER_UNMUTE)
    @PreAuthorize("hasAuthority('user:mute:any')")
    @DeleteMapping("/user/mute/{userId}")
    public ResponseEntity<ResultFormat> unmute(@PathVariable Long userId) {
        adminUserService.unmute(userId);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.POST_LOCK)
    @PreAuthorize("hasAnyAuthority('post:lock:board', 'post:lock:any')")
    @PutMapping("/post/lock/{postId}")
    public ResponseEntity<ResultFormat> lock(@PathVariable Long postId) {
        adminPostService.setLocked(postId, true);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.POST_UNLOCK)
    @PreAuthorize("hasAnyAuthority('post:lock:board', 'post:lock:any')")
    @DeleteMapping("/post/lock/{postId}")
    public ResponseEntity<ResultFormat> unlock(@PathVariable Long postId) {
        adminPostService.setLocked(postId, false);
        return ResultResponse.success(null);
    }

    private static int size(int asked) {
        return Math.min(Math.max(asked, 1), PAGE_MAX);
    }
}
