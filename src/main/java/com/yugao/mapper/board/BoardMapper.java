package com.yugao.mapper.board;

import java.util.List;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.board.Board;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BoardMapper extends BaseMapper<Board> {

    record Totals(Long boardId, long posts, long replies, Long latest) {}

    /** 每个有帖子的板块：多少帖子、多少回复、最新的是哪一帖 */
    @Select("""
        SELECT p.board_id, COUNT(*) AS posts, CAST(IFNULL(SUM(c.replies), 0) AS SIGNED) AS replies,
               CAST(SUBSTRING_INDEX(GROUP_CONCAT(p.id ORDER BY p.create_time DESC, p.id DESC), ',', 1) AS SIGNED) AS latest
        FROM discuss_post p
        LEFT JOIN (SELECT post_id, COUNT(*) AS replies FROM comment WHERE status <> 0 GROUP BY post_id) c ON c.post_id = p.id
        WHERE p.status <> 0 GROUP BY p.board_id
    """)
    List<Totals> totals();

}
