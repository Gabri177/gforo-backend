package com.yugao.mapper.brick;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.brick.BrickTip;
import com.yugao.vo.brick.BrickTipTotalVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface BrickTipMapper extends BaseMapper<BrickTip> {

    @Select("""
        SELECT comment_id AS commentId, SUM(amount) AS total
        FROM brick_tip WHERE post_id = #{postId} GROUP BY comment_id
    """)
    List<BrickTipTotalVO> totalsInPost(@Param("postId") Long postId);
}
