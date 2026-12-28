package com.yugao.controller.play;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.play.prophecy.Prophecies;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 预言帖里的两次表态。都返回最新的样子，页面不用再查一遍。 */
@RestController
@RequestMapping("/play/prophecy/{postId}")
@RequiredArgsConstructor
public class ProphecyController {

    /** yes 是我信，或者说中了 */
    public record Say(boolean yes) {}

    private final Prophecies prophecies;

    @PutMapping("/stance")
    public ResponseEntity<ResultFormat> believe(@PathVariable Long postId, @RequestBody Say say) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> prophecies.believe(postId, me, say.yes())));
    }

    @PutMapping("/verdict")
    public ResponseEntity<ResultFormat> judge(@PathVariable Long postId, @RequestBody Say say) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> prophecies.judge(postId, me, say.yes())));
    }
}
