package com.yugao.mapper.brick;

import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.brick.BrickLog;
import com.yugao.vo.brick.BrickGrantVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Mapper
public interface BrickLogMapper extends BaseMapper<BrickLog> {

    /** @return 0 表示这件事已经记过了 */
    @Insert("""
        INSERT IGNORE INTO brick_log
            (user_id, amount, balance_after, reason, ref_id, note, operator_id, batch, unique_key, day, create_time)
        VALUES (#{userId}, #{amount}, #{balanceAfter}, #{reason}, #{refId}, #{note}, #{operatorId}, #{batch}, #{uniqueKey}, #{day}, #{createTime})
    """)
    int add(BrickLog log);

    @Select("SELECT * FROM brick_log WHERE unique_key = #{key}")
    BrickLog findByKey(@Param("key") String key);

    @Update("UPDATE brick_log SET unique_key = #{to} WHERE unique_key = #{from}")
    int renameKey(@Param("from") String from, @Param("to") String to);

    @Select("SELECT COUNT(*) FROM brick_log WHERE user_id = #{userId} AND reason = #{reason} AND day = #{day}")
    int countOnDay(@Param("userId") Long userId, @Param("reason") String reason, @Param("day") LocalDate day);

    @Select("SELECT reason, COUNT(*) AS times FROM brick_log WHERE user_id = #{userId} AND day = #{day} GROUP BY reason")
    List<Map<String, Object>> countByReasonOnDay(@Param("userId") Long userId, @Param("day") LocalDate day);

    /** 给所有还没记过这件事的正常用户各写一条明细 */
    @Insert("""
        INSERT IGNORE INTO brick_log
            (user_id, amount, balance_after, reason, note, operator_id, batch, unique_key, day, create_time)
        SELECT a.user_id, #{amount}, a.balance + #{amount}, #{reason}, #{note}, #{operatorId}, #{batch},
               CONCAT(#{keyPrefix}, a.user_id), #{day}, #{createTime}
        FROM brick_account a
        JOIN user u ON u.id = a.user_id AND u.status = 1
        LEFT JOIN brick_log l ON l.unique_key = CONCAT(#{keyPrefix}, a.user_id)
        WHERE l.id IS NULL
    """)
    int addForEveryone(@Param("amount") int amount, @Param("reason") String reason, @Param("note") String note,
                       @Param("operatorId") Long operatorId, @Param("batch") String batch,
                       @Param("keyPrefix") String keyPrefix, @Param("day") LocalDate day, @Param("createTime") Date createTime);

    @Select("""
        SELECT MIN(id) AS id, MIN(operator_id) AS operatorId, MIN(user_id) AS userId, COUNT(*) AS people,
               MAX(amount) AS amount, MIN(note) AS note, MIN(create_time) AS createTime
        FROM brick_log WHERE reason = 'GRANT'
        GROUP BY batch ORDER BY id DESC LIMIT #{limit}
    """)
    List<BrickGrantVO> recentGrants(@Param("limit") int limit);
}
