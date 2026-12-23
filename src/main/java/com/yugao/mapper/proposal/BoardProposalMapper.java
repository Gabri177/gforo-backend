package com.yugao.mapper.proposal;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.proposal.BoardProposal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

@Mapper
public interface BoardProposalMapper extends BaseMapper<BoardProposal> {

    @Select("SELECT * FROM board_proposal WHERE id = #{id} FOR UPDATE")
    BoardProposal lock(@Param("id") Long id);

    @Select("SELECT id FROM board_proposal WHERE status = 1 AND deadline <= #{now} ORDER BY id LIMIT 100")
    List<Long> findOverdue(@Param("now") Date now);
}
