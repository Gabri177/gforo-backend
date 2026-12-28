package com.yugao.controller.proposal;

import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.dto.proposal.BackProposalDTO;
import com.yugao.dto.proposal.ProposalGoalDTO;
import com.yugao.dto.proposal.ProposeBoardDTO;
import com.yugao.dto.proposal.RejectProposalDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.proposal.BoardProposalService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class BoardProposalController {

    private final BoardProposalService proposalService;

    @GetMapping("/board-proposal/list")
    public ResponseEntity<ResultFormat> getPage(
            @RequestParam(name = "open", defaultValue = "true") Boolean open,
            @RequestParam(name = "currentPage", defaultValue = "1") Integer currentPage,
            @RequestParam(name = "pageSize", defaultValue = "20") Integer pageSize
    ) {
        return ResultResponse.success(proposalService.getPage(open,
                Math.max(currentPage, 1), Math.min(Math.max(pageSize, 1), 50), SecurityUtils.getLoginUserId()));
    }

    @PostMapping("/board-proposal")
    public ResponseEntity<ResultFormat> propose(@Validated @RequestBody ProposeBoardDTO dto) {
        return ResultResponse.success(DeadlockRetry.call(() -> proposalService.propose(SecurityUtils.mustGetLoginUserId(), dto)));
    }

    @PostMapping("/board-proposal/{id}/back")
    public ResponseEntity<ResultFormat> back(@PathVariable("id") Long id, @Validated @RequestBody BackProposalDTO dto) {
        return ResultResponse.success(DeadlockRetry.call(() -> proposalService.back(SecurityUtils.mustGetLoginUserId(), id, dto)));
    }

    @DeleteMapping("/board-proposal/{id}/back")
    public ResponseEntity<ResultFormat> withdraw(@PathVariable("id") Long id) {
        return ResultResponse.success(DeadlockRetry.call(() -> proposalService.withdraw(SecurityUtils.mustGetLoginUserId(), id)));
    }

    @DeleteMapping("/board-proposal/{id}")
    public ResponseEntity<ResultFormat> cancel(@PathVariable("id") Long id) {
        DeadlockRetry.run(() -> proposalService.cancel(SecurityUtils.mustGetLoginUserId(), id));
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.PROPOSAL_REJECT)
    @PreAuthorize("hasAuthority('board:proposal:any')")
    @PutMapping("/admin/board-proposal/{id}/reject")
    public ResponseEntity<ResultFormat> reject(@PathVariable("id") Long id, @Validated @RequestBody RejectProposalDTO dto) {
        DeadlockRetry.run(() -> proposalService.reject(SecurityUtils.mustGetLoginUserId(), id, dto.getNote()));
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.PROPOSAL_GOAL)
    @PreAuthorize("hasAuthority('board:proposal:any')")
    @PutMapping("/admin/board-proposal/goal")
    public ResponseEntity<ResultFormat> updateGoal(@Validated @RequestBody ProposalGoalDTO dto) {
        proposalService.updateGoal(dto.getGoal(), SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(null);
    }
}
