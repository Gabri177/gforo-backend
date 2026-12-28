package com.yugao.mapper.play;

import org.apache.ibatis.annotations.*;

import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface ProphecyMapper {

    record Prophecy(Long postId, Long authorId, String statement, Date checkTime, Date settleTime, String phase, String result) {}

    /** yes 是我信、说中了；no 是我不信、没说中 */
    record Count(Long postId, int yes, int no) {}

    String ALL = "SELECT post_id, author_id, statement, check_time, settle_time, phase, result FROM prophecy ";
    String IN = "<foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach>";
    /** 删掉的帖子先放着，恢复了再接着走 */
    String ALIVE = "JOIN discuss_post d ON d.id = p.post_id AND d.status <> 0 ";

    @Insert("INSERT INTO prophecy (post_id, author_id, statement, check_time, settle_time) VALUES (#{post}, #{author}, #{statement}, #{check}, #{settle})")
    void add(@Param("post") Long post, @Param("author") Long author, @Param("statement") String statement, @Param("check") Date check, @Param("settle") Date settle);

    @Select(ALL + "WHERE post_id = #{post}")
    Prophecy find(@Param("post") Long post);

    /** 投票和定结果都先锁住这一行，定了以后就不会再混进票来 */
    @Select(ALL + "WHERE post_id = #{post} FOR UPDATE")
    Prophecy lock(@Param("post") Long post);

    @Select("<script>" + ALL + "WHERE post_id IN " + IN + "</script>")
    List<Prophecy> findAll(@Param("posts") Collection<Long> posts);

    @Insert("INSERT INTO prophecy_stance (post_id, user_id, believe) VALUES (#{post}, #{user}, #{believe}) ON DUPLICATE KEY UPDATE believe = #{believe}")
    void believe(@Param("post") Long post, @Param("user") Long user, @Param("believe") boolean believe);

    @Insert("INSERT INTO prophecy_verdict (post_id, user_id, came_true) VALUES (#{post}, #{user}, #{right}) ON DUPLICATE KEY UPDATE came_true = #{right}")
    void judge(@Param("post") Long post, @Param("user") Long user, @Param("right") boolean right);

    @Select("SELECT believe FROM prophecy_stance WHERE post_id = #{post} AND user_id = #{user}")
    Boolean stance(@Param("post") Long post, @Param("user") Long user);

    @Select("SELECT came_true FROM prophecy_verdict WHERE post_id = #{post} AND user_id = #{user}")
    Boolean verdict(@Param("post") Long post, @Param("user") Long user);

    @Select("<script>SELECT post_id, CAST(SUM(believe) AS SIGNED) AS yes, CAST(SUM(1 - believe) AS SIGNED) AS no FROM prophecy_stance WHERE post_id IN " + IN + " GROUP BY post_id</script>")
    List<Count> stances(@Param("posts") Collection<Long> posts);

    @Select("SELECT #{post} AS post_id, CAST(IFNULL(SUM(came_true), 0) AS SIGNED) AS yes, CAST(IFNULL(SUM(1 - came_true), 0) AS SIGNED) AS no FROM prophecy_verdict WHERE post_id = #{post}")
    Count verdicts(@Param("post") Long post);

    @Select("SELECT p.post_id FROM prophecy p " + ALIVE + "WHERE p.phase = 'OPEN' AND p.check_time <= #{now} ORDER BY p.check_time LIMIT 200")
    List<Long> due(@Param("now") Date now);

    @Select("SELECT p.post_id FROM prophecy p " + ALIVE + "WHERE p.phase = 'CHECKING' AND p.settle_time <= #{now} ORDER BY p.settle_time LIMIT 200")
    List<Long> overdue(@Param("now") Date now);

    /** 抢到的那一台才去通知大家。后端停过一阵的话，至少留到 until，不然没人来得及投 */
    @Update("UPDATE prophecy SET phase = 'CHECKING', settle_time = GREATEST(settle_time, #{until}) WHERE post_id = #{post} AND phase = 'OPEN' AND check_time <= #{now}")
    int startChecking(@Param("post") Long post, @Param("now") Date now, @Param("until") Date until);

    @Update("UPDATE prophecy SET phase = 'SETTLED', result = #{result} WHERE post_id = #{post}")
    void settle(@Param("post") Long post, @Param("result") String result);

    /** 删掉的这段时间没人能投，恢复以后重新给几天 */
    @Update("UPDATE prophecy SET settle_time = GREATEST(settle_time, #{until}) WHERE post_id = #{post} AND phase <> 'SETTLED' AND check_time <= #{now}")
    void giveTime(@Param("post") Long post, @Param("until") Date until, @Param("now") Date now);

    /** 表过态的人。only 是只要信的或只要不信的。注销的、拉黑了楼主的不算 */
    @Select("""
    <script>
    SELECT s.user_id FROM prophecy_stance s JOIN user u ON u.id = s.user_id AND u.status &lt;&gt; 0
    WHERE s.post_id = #{post} <if test='only != null'>AND s.believe = #{only}</if>
      AND NOT EXISTS (SELECT 1 FROM user_block b WHERE b.user_id = s.user_id AND b.blocked_id = #{author})
    ORDER BY s.create_time
    </script>
    """)
    List<Long> people(@Param("post") Long post, @Param("author") Long author, @Param("only") Boolean only);

    @Select("SELECT COUNT(*) FROM prophecy p " + ALIVE + "WHERE p.author_id = #{user} AND p.result = 'RIGHT'")
    int right(@Param("user") Long user);

    @Select("SELECT p.author_id FROM prophecy p " + ALIVE + "WHERE p.result = 'RIGHT' GROUP BY p.author_id HAVING COUNT(*) >= #{value}")
    List<Long> rightOf(@Param("value") int value);
}
