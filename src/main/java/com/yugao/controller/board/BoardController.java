package com.yugao.controller.board;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import com.yugao.result.ResultResponse;
import com.yugao.util.security.SecurityUtils;
import com.yugao.service.business.community.SocialService;
import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.dto.board.AddBoardDTO;
import com.yugao.dto.board.UpdateBoardDTO;
import com.yugao.result.ResultFormat;
import com.yugao.service.business.board.BoardBusinessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/board")
@RequiredArgsConstructor
public class BoardController {

    private final BoardBusinessService boardBusinessService;
    private final SocialService socialService;

    @GetMapping
    public ResponseEntity<ResultFormat> getBoardList(){
        return boardBusinessService.getBoardInfoList();
    }

    /** 我关注了哪些板块 */
    @GetMapping("/follow")
    public ResponseEntity<ResultFormat> followedBoards() {
        return ResultResponse.success(socialService.followedBoards(SecurityUtils.mustGetLoginUserId()));
    }

    @GetMapping("/follow/{boardId}")
    public ResponseEntity<ResultFormat> followState(@PathVariable Long boardId) {
        return ResultResponse.success(socialService.boardState(SecurityUtils.getLoginUserId(), boardId));
    }

    @PostMapping("/follow/{boardId}")
    public ResponseEntity<ResultFormat> follow(@PathVariable Long boardId) {
        return ResultResponse.success(socialService.followBoard(SecurityUtils.mustGetLoginUserId(), boardId, true));
    }

    @DeleteMapping("/follow/{boardId}")
    public ResponseEntity<ResultFormat> unfollow(@PathVariable Long boardId) {
        return ResultResponse.success(socialService.followBoard(SecurityUtils.mustGetLoginUserId(), boardId, false));
    }

    @PreAuthorize("hasAnyAuthority('board:detail:any')")
    @GetMapping("/detail")
    public ResponseEntity<ResultFormat> getAllBoardDetail() {

        return boardBusinessService.getAllBoardDetail();
    }

    @Logged(AdminActionEnum.BOARD_UPDATE)
    @PreAuthorize("hasAnyAuthority('board:update:any')")
    @PutMapping("/update")
    public ResponseEntity<ResultFormat> updateBoard(
            @Validated @RequestBody UpdateBoardDTO dto
            ) {

        return boardBusinessService.updateBoard(dto);
    }

    @Logged(AdminActionEnum.BOARD_ADD)
    @PreAuthorize("hasAnyAuthority('board:add:any')")
    @PostMapping("/add")
    public ResponseEntity<ResultFormat> addBoard(
            @Validated @RequestBody AddBoardDTO dto
            ) {
        return boardBusinessService.addBoard(dto);
    }

}
