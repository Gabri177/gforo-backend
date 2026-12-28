package com.yugao.controller.play;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.play.challenge.Challenges;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.util.security.SecurityUtils;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/play/challenge/{postId}")
@RequiredArgsConstructor
public class ChallengeController {

    /** teamId 空的就是不挑；fresh 是自己开一队 */
    public record Join(Long teamId, boolean fresh) {}

    public record CheckIn(@Size(max = 60) String note) {}

    private final Challenges challenges;

    /** 不登录也能看 */
    @GetMapping("/teams")
    public ResponseEntity<ResultFormat> teams(@PathVariable Long postId, @RequestParam(name = "from", defaultValue = "0") int from) {
        return ResultResponse.success(challenges.teams(postId, SecurityUtils.getLoginUserId(), from));
    }

    @PostMapping("/join")
    public ResponseEntity<ResultFormat> join(@PathVariable Long postId, @RequestBody Join join) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> challenges.join(postId, me, join.teamId(), join.fresh())));
    }

    @PostMapping("/leave")
    public ResponseEntity<ResultFormat> leave(@PathVariable Long postId) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> challenges.leave(postId, me)));
    }

    @PostMapping("/check-in")
    public ResponseEntity<ResultFormat> checkIn(@PathVariable Long postId, @Validated @RequestBody CheckIn checkIn) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> challenges.checkIn(postId, me, checkIn.note())));
    }

    @PostMapping("/nudge/{userId}")
    public ResponseEntity<ResultFormat> nudge(@PathVariable Long postId, @PathVariable Long userId) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> challenges.nudge(postId, me, userId)));
    }
}
