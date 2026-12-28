package com.yugao.controller.summary;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.summary.PostSummaries;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** 长帖子的省流总结。谁都能看，登录了才能让 AI 去写。 */
@RestController
@RequestMapping("/post/summary/{postId}")
@RequiredArgsConstructor
public class SummaryController {

    private final PostSummaries summaries;

    @GetMapping
    public ResponseEntity<ResultFormat> see(@PathVariable("postId") Long postId) {
        return ResultResponse.success(summaries.see(postId));
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping
    public ResponseEntity<ResultFormat> write(@PathVariable("postId") Long postId) {
        return ResultResponse.success(summaries.write(postId, SecurityUtils.mustGetLoginUserId()));
    }
}
