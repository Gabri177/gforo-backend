package com.yugao.mapper.brick;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.brick.BrickAccount;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface BrickAccountMapper extends BaseMapper<BrickAccount> {

    /** 已经有了就只锁住那一行。用 INSERT IGNORE 的话，两个请求同时来会互相等死。 */
    @Insert("INSERT INTO brick_account (user_id) VALUES (#{userId}) ON DUPLICATE KEY UPDATE user_id = VALUES(user_id)")
    void open(@Param("userId") Long userId);

    @Select("SELECT * FROM brick_account WHERE user_id = #{userId} FOR UPDATE")
    BrickAccount lock(@Param("userId") Long userId);

    @Update("UPDATE brick_account SET balance = #{balance} WHERE user_id = #{userId}")
    void setBalance(@Param("userId") Long userId, @Param("balance") long balance);

    @Insert("INSERT IGNORE INTO brick_account (user_id) SELECT id FROM user WHERE status = 1")
    void openForEveryone();

    /** 把这一批明细加到余额上，要和写明细放在同一个事务里 */
    @Update("""
        UPDATE brick_account a
        JOIN brick_log l ON l.reason = #{reason} AND l.batch = #{batch} AND l.user_id = a.user_id
        SET a.balance = a.balance + l.amount
    """)
    int applyBatch(@Param("reason") String reason, @Param("batch") String batch);
}
