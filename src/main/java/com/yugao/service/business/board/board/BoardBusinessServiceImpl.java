package com.yugao.service.business.board.board;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.domain.board.Board;
import com.yugao.dto.board.AddBoardDTO;
import com.yugao.dto.board.UpdateBoardDTO;
import com.yugao.enums.StatusEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.board.BoardBusinessService;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.validator.BoardValidator;
import com.yugao.vo.board.BoardInfosItemVO;
import com.yugao.vo.board.BoardInfosVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BoardBusinessServiceImpl implements BoardBusinessService {

    private final BoardService boardService;
    private final DiscussPostService discussPostService;
    private final VOBuilder VOBuilder;
    private final BoardValidator boardValidator;

    @Override
    public ResponseEntity<ResultFormat> getBoardInfoList() {
        BoardInfosVO boardInfosVO = new BoardInfosVO();
        List<Board> boards = boardService.getAllBoard(StatusEnum.NORMAL);
        boardInfosVO.setTotalCount((long) boards.size());
        boardInfosVO.setBoardInfos(VOBuilder.buildBoardInfosItemVOs(boards));
        return ResultResponse.success(boardInfosVO);
    }

    @Override
    public ResponseEntity<ResultFormat> getAllBoardDetail() {

        return ResultResponse.success(
                boardService.getAllBoard(StatusEnum.NULL)
        );
    }

    @Override
    public ResponseEntity<ResultFormat> updateBoard(UpdateBoardDTO dto) {

        Board before = boardService.getBoardById(dto.getId());
        if (before == null)
            throw new BusinessException(ResultCodeEnum.BOARD_NOT_FOUND);
        // 有了帖子再改，会把匿名写的都露出来，或者让原来署名的变成没有代号的
        if (dto.getAnonymous() != null && !dto.getAnonymous().equals(before.getAnonymous()) && discussPostService.countAllInBoard(dto.getId()) > 0)
            throw new BusinessException(ResultCodeEnum.BOARD_NOT_EMPTY);
        Board board = new Board();
        BeanUtils.copyProperties(dto, board);
        AdminNote.about(AdminNote.BOARD, dto.getId(), dto.getName());
        AdminNote.add("hidden", dto.getStatus() == StatusEnum.NORMAL ? null : true);
        boardService.updateBoard(board);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> addBoard(AddBoardDTO dto) {

        Board board = new Board();
        BeanUtils.copyProperties(dto, board);
        board.setStatus(StatusEnum.NORMAL);
        board.setCreateTime(new Date());
        boardService.addBoard(board);
        AdminNote.about(AdminNote.BOARD, board.getId(), board.getName());
        return ResultResponse.success(null);
    }
}
