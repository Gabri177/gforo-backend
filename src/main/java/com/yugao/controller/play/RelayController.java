package com.yugao.controller.play;

import com.yugao.aspect.Logged;
import com.yugao.dto.play.PassageDTO;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.play.relay.Relays;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/play/relay")
@RequiredArgsConstructor
public class RelayController {

    /** passageId 是空的就是收回这一票 */
    public record Vote(int round, Long passageId) {}

    private final Relays relays;

    /** 不登录也能看 */
    @GetMapping("/{postId}/candidates")
    public ResponseEntity<ResultFormat> candidates(@PathVariable Long postId, @RequestParam(name = "newest", defaultValue = "false") boolean newest,
                                                   @RequestParam(name = "from", defaultValue = "0") int from) {
        return ResultResponse.success(relays.candidates(postId, SecurityUtils.getLoginUserId(), newest, from));
    }

    @PostMapping("/{postId}/passages")
    public ResponseEntity<ResultFormat> write(@PathVariable Long postId, @Validated @RequestBody PassageDTO dto) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> relays.write(postId, me, dto.round(), dto.content())));
    }

    @PutMapping("/{postId}/vote")
    public ResponseEntity<ResultFormat> vote(@PathVariable Long postId, @RequestBody Vote vote) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> relays.vote(postId, me, vote.round(), vote.passageId())));
    }

    /** 自己的、楼主撤自己帖子里的，都不算管理操作，不记 */
    @Logged(AdminActionEnum.PASSAGE_DELETE)
    @DeleteMapping("/passages/{id}")
    public ResponseEntity<ResultFormat> remove(@PathVariable Long id) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> relays.remove(id, me)));
    }

    @PostMapping("/{postId}/finish")
    public ResponseEntity<ResultFormat> finish(@PathVariable Long postId) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> relays.finish(postId, me)));
    }
}
