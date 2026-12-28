package com.yugao.mapper.town;

import org.apache.ibatis.annotations.*;

import java.util.Date;
import java.util.List;

/** 像素画布。会同时有很多人画，所以每一步都是一句 SQL 做完，不先读再写。 */
@Mapper
public interface CanvasMapper {

    record Canvas(Long id, String season, byte[] pixels, long version, long painted) {}
    record Picture(String season, long painted) {}
    record Mark(Long userId, Date createTime) {}

    @Select("SELECT id, season, pixels, version, painted FROM pixel_canvas WHERE season = #{season}")
    Canvas of(@Param("season") String season);

    /** 几台后端同时开这个月的新画布，只有一张会留下 */
    @Insert("INSERT IGNORE INTO pixel_canvas (season, pixels) VALUES (#{season}, REPEAT(CHAR(0), #{size}))")
    int open(@Param("season") String season, @Param("size") int size);

    @Select("SELECT season, painted FROM pixel_canvas WHERE season <> #{season} AND painted > 0 ORDER BY season DESC LIMIT #{size}")
    List<Picture> finished(@Param("season") String season, @Param("size") int size);

    @Insert("INSERT IGNORE INTO pixel_painter (user_id, last_time) VALUES (#{user}, '2000-01-01')")
    int join(@Param("user") Long user);

    /** 隔够了才拿得到这一笔。同一个人同时点很多次，也只有一次能成 */
    @Update("""
    UPDATE pixel_painter SET last_time = NOW(3), painted = painted + 1
    WHERE user_id = #{user} AND last_time <= NOW(3) - INTERVAL #{seconds} SECOND
    """)
    int take(@Param("user") Long user, @Param("seconds") int seconds);

    /** 还要等几秒，可以画了是 0 或负数。没画过是 null */
    @Select("SELECT CAST(CEIL(#{seconds} - TIMESTAMPDIFF(MICROSECOND, last_time, NOW(3)) / 1000000) AS SIGNED) FROM pixel_painter WHERE user_id = #{user}")
    Long left(@Param("user") Long user, @Param("seconds") int seconds);

    @Insert("""
    INSERT INTO pixel (canvas_id, spot, user_id, create_time) VALUES (#{canvas}, #{spot}, #{user}, #{now})
    ON DUPLICATE KEY UPDATE user_id = VALUES(user_id), create_time = VALUES(create_time)
    """)
    int sign(@Param("canvas") Long canvas, @Param("spot") int spot, @Param("user") Long user, @Param("now") Date now);

    /** 只换掉这一个点，别人同时画的不会被盖回去 */
    @Update("""
    UPDATE pixel_canvas SET pixels = INSERT(pixels, #{spot} + 1, 1, CHAR(#{colour})), version = version + 1, painted = painted + 1
    WHERE id = #{canvas}
    """)
    int put(@Param("canvas") Long canvas, @Param("spot") int spot, @Param("colour") int colour);

    @Select("SELECT version FROM pixel_canvas WHERE id = #{canvas}")
    long version(@Param("canvas") Long canvas);

    @Select("SELECT user_id, create_time FROM pixel WHERE canvas_id = #{canvas} AND spot = #{spot}")
    Mark at(@Param("canvas") Long canvas, @Param("spot") int spot);

    /** 一块地方里最后是哪些人画的，画得多的在前 */
    @Select("SELECT user_id FROM pixel WHERE canvas_id = #{canvas} AND " + INSIDE + " GROUP BY user_id ORDER BY COUNT(*) DESC, user_id LIMIT #{size}")
    List<Long> painters(@Param("canvas") Long canvas, @Param("side") int side, @Param("x") int x, @Param("y") int y,
                        @Param("width") int width, @Param("height") int height, @Param("size") int size);

    @Delete("DELETE FROM pixel WHERE canvas_id = #{canvas} AND " + INSIDE)
    int unsign(@Param("canvas") Long canvas, @Param("side") int side, @Param("x") int x, @Param("y") int y,
               @Param("width") int width, @Param("height") int height);

    /** 锁住这一行再读，擦的时候别人画的要等一下 */
    @Select("SELECT id, season, pixels, version, painted FROM pixel_canvas WHERE id = #{canvas} FOR UPDATE")
    Canvas hold(@Param("canvas") Long canvas);

    @Update("UPDATE pixel_canvas SET pixels = #{pixels}, version = version + 1 WHERE id = #{canvas}")
    int replace(@Param("canvas") Long canvas, @Param("pixels") byte[] pixels);

    String INSIDE = "spot DIV #{side} BETWEEN #{y} AND #{y} + #{height} - 1 AND spot MOD #{side} BETWEEN #{x} AND #{x} + #{width} - 1";
}
