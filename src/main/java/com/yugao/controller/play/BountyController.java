package com.yugao.controller.play;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.play.bounty.BountyPlay;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/play/bounty")
@RequiredArgsConstructor
public class BountyController {

    private final BountyPlay bounty;

    /** 楼主采纳一条回复，砖马上给对方 */
    @PostMapping("/{postId}/accept/{commentId}")
    public ResponseEntity<ResultFormat> accept(@PathVariable("postId") Long postId, @PathVariable("commentId") Long commentId) {
        return ResultResponse.success(bounty.accept(postId, commentId, SecurityUtils.mustGetLoginUserId()));
    }
}
