package com.yugao.service.handler;

import com.yugao.domain.board.Board;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.StatusEnum;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.vo.post.CurrentPageItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 别处提到帖子时用的卡片：公告带的帖子、正文里引用的帖子。删掉的、板块被隐藏的都不给。 */
@Component
@RequiredArgsConstructor
public class PostCards {

    private final DiscussPostService discussPostService;
    private final BoardService boardService;
    private final VOBuilder VOBuilder;

    public Map<Long, CurrentPageItemVO> of(Collection<Long> ids) {
        List<DiscussPost> visible = visible(ids);
        if (visible.isEmpty())
            return Map.of();
        return VOBuilder.buildCurrentPageItemVOList(visible).stream()
                .collect(Collectors.toMap(item -> item.getDiscussPosts().getId(), Function.identity()));
    }

    public boolean allVisible(Collection<Long> ids) {
        return visible(ids).size() == Set.copyOf(ids).size();
    }

    private List<DiscussPost> visible(Collection<Long> ids) {
        List<Long> wanted = ids.stream().distinct().toList();
        if (wanted.isEmpty())
            return List.of();
        Set<Long> boards = boardService.getAllBoard(StatusEnum.NORMAL).stream().map(Board::getId).collect(Collectors.toSet());
        return discussPostService.getDiscussPostsByIds(wanted).stream()
                .filter(post -> boards.contains(post.getBoardId())).toList();
    }
}
