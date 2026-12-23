package com.yugao.mapper.proposal;

import com.yugao.domain.proposal.ProposalBacking;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ProposalBackingMapper {

    @Select("SELECT amount FROM board_proposal_backing WHERE proposal_id = #{proposalId} AND user_id = #{userId}")
    Integer findAmount(@Param("proposalId") Long proposalId, @Param("userId") Long userId);

    @Insert("INSERT INTO board_proposal_backing (proposal_id, user_id, amount) VALUES (#{proposalId}, #{userId}, #{amount}) " +
            "ON DUPLICATE KEY UPDATE amount = amount + VALUES(amount)")
    void add(@Param("proposalId") Long proposalId, @Param("userId") Long userId, @Param("amount") int amount);

    @Delete("DELETE FROM board_proposal_backing WHERE proposal_id = #{proposalId} AND user_id = #{userId}")
    void remove(@Param("proposalId") Long proposalId, @Param("userId") Long userId);

    /** 按用户 id 排，退砖时按这个顺序锁账户 */
    @Select("SELECT * FROM board_proposal_backing WHERE proposal_id = #{proposalId} ORDER BY user_id")
    List<ProposalBacking> findByProposal(@Param("proposalId") Long proposalId);

    @Select("""
        <script>
        SELECT * FROM board_proposal_backing WHERE user_id = #{userId} AND proposal_id IN
        <foreach collection="proposalIds" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
    """)
    List<ProposalBacking> findMine(@Param("userId") Long userId, @Param("proposalIds") List<Long> proposalIds);
}
