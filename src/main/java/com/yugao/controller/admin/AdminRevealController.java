package com.yugao.controller.admin;

import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.AdminActionEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.aspect.Logged;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.UserHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** 匿名内容是谁写的。只在处理违规时用，每看一次都会记在操作记录里，所以用 POST。 */
@RestController
@RequestMapping("/admin/reveal")
@PreAuthorize("hasAnyAuthority('post:reveal:any')")
@RequiredArgsConstructor
public class AdminRevealController {

    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final UserHandler userHandler;

    /** type 是 post 或 comment */
    @Logged(AdminActionEnum.AUTHOR_REVEAL)
    @PostMapping("/{type}/{id}")
    public ResponseEntity<ResultFormat> reveal(@PathVariable String type, @PathVariable Long id) {
        Long author;
        if ("comment".equals(type)) {
            Comment comment = commentService.findCommentById(id);
            if (comment == null)
                throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
            AdminNote.about(comment);
            author = comment.getUserId();
        } else {
            DiscussPost post = discussPostService.getDiscussPostById(id);
            if (post == null)
                throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
            AdminNote.about(post);
            author = post.getUserId();
        }
        return ResultResponse.success(UserConverter.toSimpleVO(userHandler.getUser(author)));
    }
}
