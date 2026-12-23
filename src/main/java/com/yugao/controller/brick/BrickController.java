package com.yugao.controller.brick;

import com.yugao.util.db.DeadlockRetry;
import com.yugao.dto.brick.GrantBricksDTO;
import com.yugao.dto.brick.TipBricksDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.brick.BrickService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class BrickController {

    private final BrickService brickService;

    @GetMapping("/brick/me")
    public ResponseEntity<ResultFormat> getMine() {
        return ResultResponse.success(brickService.getMine(SecurityUtils.mustGetLoginUserId()));
    }

    @GetMapping("/brick/log")
    public ResponseEntity<ResultFormat> getLogs(
            @RequestParam(name = "currentPage", defaultValue = "1") Integer currentPage,
            @RequestParam(name = "pageSize", defaultValue = "20") Integer pageSize
    ) {
        return ResultResponse.success(brickService.getLogs(SecurityUtils.mustGetLoginUserId(),
                Math.max(currentPage, 1), Math.min(Math.max(pageSize, 1), 50)));
    }

    @PostMapping("/brick/check-in")
    public ResponseEntity<ResultFormat> checkIn() {
        return ResultResponse.success(DeadlockRetry.call(() -> brickService.checkIn(SecurityUtils.mustGetLoginUserId())));
    }

    @PostMapping("/brick/tip")
    public ResponseEntity<ResultFormat> tip(@Validated @RequestBody TipBricksDTO dto) {
        return ResultResponse.success(DeadlockRetry.call(() -> brickService.tip(SecurityUtils.mustGetLoginUserId(), dto)));
    }

    @GetMapping("/brick/tips/{postId}")
    public ResponseEntity<ResultFormat> getTips(@PathVariable("postId") Long postId) {
        return ResultResponse.success(brickService.getTips(postId));
    }

    @PreAuthorize("hasAuthority('brick:grant:any')")
    @PostMapping("/admin/brick/grant")
    public ResponseEntity<ResultFormat> grant(@Validated @RequestBody GrantBricksDTO dto) {
        Long operatorId = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> dto.getUserId() == null
                ? brickService.grantEveryone(operatorId, dto)
                : brickService.grant(operatorId, dto)));
    }

    @PreAuthorize("hasAuthority('brick:grant:any')")
    @GetMapping("/admin/brick/grants")
    public ResponseEntity<ResultFormat> getRecentGrants() {
        return ResultResponse.success(brickService.getRecentGrants(20));
    }
}
