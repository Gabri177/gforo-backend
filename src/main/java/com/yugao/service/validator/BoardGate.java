package com.yugao.service.validator;

import com.yugao.domain.board.Board;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.data.board.BoardService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 这个板块现在能不能发言。 */
@Component
@RequiredArgsConstructor
public class BoardGate {

    private final BoardService boardService;

    public static boolean closed(Board board) {
        return board.getCloseTime() != null && !board.getCloseTime().after(new Date());
    }

    /** 板块要在，也没有到封存的时候。 */
    public Board checkOpen(Long boardId) {
        Board board = boardId == null ? null : boardService.getBoardById(boardId);
        if (board == null || board.getStatus() != StatusEnum.NORMAL)
            throw new BusinessException(ResultCodeEnum.BOARD_NOT_FOUND);
        if (closed(board))
            throw new BusinessException(ResultCodeEnum.BOARD_CLOSED);
        return board;
    }
}
