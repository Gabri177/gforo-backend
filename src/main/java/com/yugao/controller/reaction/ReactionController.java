package com.yugao.controller.reaction;

import com.yugao.enums.ReactionKindEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.reaction.ReactionService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** 用表情回应帖子和回复。能点赞的人就能用。 */
@RestController
@RequestMapping("/reaction")
@RequiredArgsConstructor
public class ReactionController {

    private final ReactionService reactions;

    /** 整个帖子里各层收到的，没登录也能看 */
    @GetMapping("/{postId}")
    public ResponseEntity<ResultFormat> of(@PathVariable("postId") Long postId) {
        return ResultResponse.success(reactions.of(postId, SecurityUtils.getLoginUserId()));
    }

    @PreAuthorize("hasAuthority('like:post')")
    @PutMapping("/post/{postId}/{kind}")
    public ResponseEntity<ResultFormat> post(@PathVariable("postId") Long postId, @PathVariable("kind") ReactionKindEnum kind) {
        reactions.toPost(SecurityUtils.mustGetLoginUserId(), postId, kind);
        return ResultResponse.success(null);
    }

    @PreAuthorize("hasAuthority('like:post')")
    @DeleteMapping("/post/{postId}")
    public ResponseEntity<ResultFormat> unPost(@PathVariable("postId") Long postId) {
        reactions.toPost(SecurityUtils.mustGetLoginUserId(), postId, null);
        return ResultResponse.success(null);
    }

    @PreAuthorize("hasAuthority('like:comment')")
    @PutMapping("/comment/{commentId}/{kind}")
    public ResponseEntity<ResultFormat> comment(@PathVariable("commentId") Long commentId, @PathVariable("kind") ReactionKindEnum kind) {
        reactions.toComment(SecurityUtils.mustGetLoginUserId(), commentId, kind);
        return ResultResponse.success(null);
    }

    @PreAuthorize("hasAuthority('like:comment')")
    @DeleteMapping("/comment/{commentId}")
    public ResponseEntity<ResultFormat> unComment(@PathVariable("commentId") Long commentId) {
        reactions.toComment(SecurityUtils.mustGetLoginUserId(), commentId, null);
        return ResultResponse.success(null);
    }
}
