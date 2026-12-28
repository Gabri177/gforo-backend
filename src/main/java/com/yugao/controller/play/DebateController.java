package com.yugao.controller.play;

import com.yugao.enums.DebateSideEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.play.debate.DebatePlay;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/play/debate")
@RequiredArgsConstructor
public class DebateController {

    private final DebatePlay debate;

    /** 现在几比几，没登录也能看 */
    @GetMapping("/{postId}")
    public ResponseEntity<ResultFormat> score(@PathVariable("postId") Long postId) {
        return ResultResponse.success(debate.score(postId));
    }

    /** 站到一边，或者换到另一边 */
    @PutMapping("/{postId}/{side}")
    public ResponseEntity<ResultFormat> choose(@PathVariable("postId") Long postId, @PathVariable("side") DebateSideEnum side) {
        return ResultResponse.success(debate.choose(postId, side, SecurityUtils.mustGetLoginUserId()));
    }
}
