package com.yugao.mapper.title;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.domain.title.UserTitle;
import com.yugao.vo.title.TitlePersonVO;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface UserTitleMapper extends BaseMapper<UserTitle> {

    /** 已经有了就什么都不做，返回 0 */
    @Insert("INSERT IGNORE INTO user_title (user_id, title_id, gain_time) VALUES (#{userId}, #{titleId}, #{now})")
    int grant(@Param("userId") Long userId, @Param("titleId") Long titleId, @Param("now") LocalDateTime now);

    /** 经验够的人都补上 */
    @Insert("""
    INSERT IGNORE INTO user_title (user_id, title_id, gain_time)
    SELECT id, #{titleId}, #{now} FROM user WHERE exp_points >= #{exp} AND status <> 0
    """)
    int grantByExp(@Param("titleId") Long titleId, @Param("exp") Integer exp, @Param("now") LocalDateTime now);

    @Select("""
    SELECT u.id, u.username, u.nickname, u.header_url, 1 AS owned, IFNULL(u.title_id = ut.title_id, 0) AS wearing, ut.gain_time
    FROM user_title ut JOIN user u ON u.id = ut.user_id
    WHERE ut.title_id = #{titleId} AND u.status <> 0
    ORDER BY ut.gain_time DESC, u.id DESC
    """)
    List<TitlePersonVO> findHolders(Page<TitlePersonVO> page, @Param("titleId") Long titleId);

    /** 按名字找人，顺便看看有没有这个称号。名字完全一样的排最前面 */
    @Select("""
    SELECT u.id, u.username, u.nickname, u.header_url, ut.user_id IS NOT NULL AS owned,
           IFNULL(u.title_id = ut.title_id, 0) AS wearing, ut.gain_time
    FROM user u LEFT JOIN user_title ut ON ut.user_id = u.id AND ut.title_id = #{titleId}
    WHERE u.status <> 0 AND (INSTR(u.username, #{keyword}) > 0 OR INSTR(u.nickname, #{keyword}) > 0)
    ORDER BY u.username = #{keyword} OR IFNULL(u.nickname = #{keyword}, 0) DESC, u.update_time DESC, u.id DESC
    """)
    List<TitlePersonVO> searchPeople(Page<TitlePersonVO> page, @Param("titleId") Long titleId, @Param("keyword") String keyword);

    /** 0 是自己选了不佩戴 */
    @Update("UPDATE user SET title_id = #{titleId} WHERE id = #{userId}")
    void wear(@Param("userId") Long userId, @Param("titleId") Long titleId);

    /** 还戴着 from，或者从来没选过的人，才换成新的 */
    @Update("UPDATE user SET title_id = #{titleId} WHERE id = #{userId} AND (title_id IS NULL OR title_id = #{from})")
    void wearIfFollowing(@Param("userId") Long userId, @Param("from") Long from, @Param("titleId") Long titleId);

    /** 加了一个等级以后，原来戴着下面那一级、经验又正好在这一级的人，换成这一级 */
    @Update("""
    <script>
    UPDATE user SET title_id = #{titleId}, update_time = update_time
    WHERE exp_points &gt;= #{exp} AND (title_id IS NULL OR title_id = #{below})
    <if test="next != null">AND exp_points &lt; #{next}</if>
    </script>
    """)
    void wearByExp(@Param("titleId") Long titleId, @Param("below") Long below, @Param("exp") Integer exp, @Param("next") Integer next);

    /** 称号没了：戴着它的人，换回自己最高的等级。userId 不填就是所有人 */
    @Update("""
    <script>
    UPDATE user u
    SET u.title_id = (SELECT t.id FROM user_title ut JOIN title t ON t.id = ut.title_id
                      WHERE ut.user_id = u.id AND t.condition_type = 'exp' AND t.id &lt;&gt; #{titleId}
                      ORDER BY t.condition_value DESC LIMIT 1),
        u.update_time = u.update_time
    WHERE u.title_id = #{titleId}
    <if test="userId != null">AND u.id = #{userId}</if>
    </script>
    """)
    void takeOff(@Param("titleId") Long titleId, @Param("userId") Long userId);
}
