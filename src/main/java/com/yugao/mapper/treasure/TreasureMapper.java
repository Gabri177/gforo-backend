package com.yugao.mapper.treasure;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/** 寻宝砖。一块只归一个人、一个人一天一块，都靠唯一键和带条件的 UPDATE，不先查再写。 */
@Mapper
public interface TreasureMapper {

    record Treasure(Integer slot, Long postId, Integer amount, Long finderId) {}

    @Select("SELECT slot, post_id, amount, finder_id FROM treasure WHERE day = #{day} ORDER BY slot")
    List<Treasure> of(@Param("day") LocalDate day);

    @Select("SELECT slot, post_id, amount, finder_id FROM treasure WHERE day = #{day} AND post_id = #{post}")
    Treasure in(@Param("day") LocalDate day, @Param("post") Long post);

    @Select("SELECT EXISTS(SELECT 1 FROM treasure WHERE day = #{day} AND finder_id = #{user})")
    boolean hasFound(@Param("day") LocalDate day, @Param("user") Long user);

    @Select("SELECT COUNT(*) FROM treasure WHERE day = #{day} AND finder_id IS NULL AND slot < #{count}")
    int left(@Param("day") LocalDate day, @Param("count") int count);

    /** 能藏的帖子：谁都看得见、不匿名，最近有人说话的在前 */
    @Select("""
    SELECT p.id FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1 AND b.anonymous = 0
    WHERE p.status <> 0 ORDER BY p.last_reply_time DESC, p.id DESC LIMIT #{limit}
    """)
    List<Long> places(@Param("limit") int limit);

    /** 返回 0 是别的服务器已经藏好了这一块，或者这个帖子里已经有了 */
    @Insert("INSERT IGNORE INTO treasure (day, slot, post_id, amount) VALUES (#{day}, #{slot}, #{post}, #{amount})")
    int hide(@Param("day") LocalDate day, @Param("slot") int slot, @Param("post") Long post, @Param("amount") int amount);

    /** 帖子没了，或者板块藏起来、改成匿名了，还没被挖走的收回来，换个地方藏 */
    @Delete("""
    DELETE t FROM treasure t
    LEFT JOIN discuss_post p ON p.id = t.post_id AND p.status <> 0
    LEFT JOIN board b ON b.id = p.board_id AND b.status = 1 AND b.anonymous = 0
    WHERE t.day = #{day} AND t.finder_id IS NULL AND b.id IS NULL
    """)
    int takeBack(@Param("day") LocalDate day);

    /** 返回 0 是慢了一步。今天已经挖到过一块的，会撞上唯一键报错 */
    @Update("UPDATE treasure SET finder_id = #{user}, found_time = NOW() WHERE day = #{day} AND post_id = #{post} AND finder_id IS NULL")
    int take(@Param("day") LocalDate day, @Param("post") Long post, @Param("user") Long user);
}
