package com.yugao.service.business.moderation;

import com.yugao.security.LoginUser;
import com.yugao.service.data.permission.BoardPosterService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 有的权限管所有板块（:any），有的只管自己的板块（:board）。 */
@Component
@RequiredArgsConstructor
public class BoardRights {

    private final BoardPosterService boardPosterService;

    /** @param action 去掉最后一段的权限，比如 post:delete */
    public boolean may(String action, Long boardId) {
        List<Long> boards = boards(action);
        return boards == null || boards.contains(boardId);
    }

    /** 在哪些板块里能做这件事。null 是所有板块。 */
    public List<Long> boards(String action) {
        LoginUser me = SecurityUtils.getLoginUser();
        if (me == null)
            return List.of();
        if (me.hasAuthority(action + ":any"))
            return null;
        return me.hasAuthority(action + ":board") ? boardPosterService.getBoardIdsByUserId(me.getId()) : List.of();
    }
}
