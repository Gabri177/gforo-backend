package com.yugao.mapper.play;

import org.apache.ibatis.annotations.*;

import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface RelayMapper {

    record Relay(Long postId, int hours, int chapters, int round, Date roundEnd, Date doneTime) {
        public boolean done() {
            return doneTime != null;
        }
    }

    record Passage(Long id, Long postId, int round, Long userId, String content, boolean chosen, boolean removed, Date createTime, int votes) {}

    /** 一个人接进去了几段 */
    record Share(Long userId, int passages) {}

    /** @param candidates 这一轮有几段 */
    record Progress(Long postId, int chapters, int round, Date roundEnd, Date doneTime, int candidates, int written) {}

    String RELAY = "SELECT post_id, hours, chapters, round, round_end, done_time FROM relay ";
    String PASSAGE = "SELECT p.id, p.post_id, p.round, p.user_id, p.content, p.chosen, p.removed, p.create_time, " +
            "(SELECT COUNT(*) FROM relay_vote v WHERE v.passage_id = p.id) AS votes FROM relay_passage p ";
    /** 这一轮能看到的。匿名板块里不按拉黑藏，藏了就等于说出了是谁 */
    String SHOWN = "p.post_id = #{post} AND p.round = #{round} AND p.removed = 0 " +
            "<if test='me != null'>AND NOT EXISTS (SELECT 1 FROM user_block b WHERE b.user_id = #{me} AND b.blocked_id = p.user_id)</if> ";

    @Insert("INSERT INTO relay (post_id, hours, chapters, round_end) VALUES (#{post}, #{hours}, #{chapters}, #{end})")
    void add(@Param("post") Long post, @Param("hours") int hours, @Param("chapters") int chapters, @Param("end") Date end);

    @Select(RELAY + "WHERE post_id = #{post}")
    Relay find(@Param("post") Long post);

    /** 写、投、换轮都先锁住这一行，换轮的那一刻不会有票漏掉或者算到下一轮 */
    @Select(RELAY + "WHERE post_id = #{post} FOR UPDATE")
    Relay lock(@Param("post") Long post);

    @Update("UPDATE relay SET round = #{round}, round_end = #{end}, done_time = #{done} WHERE post_id = #{post}")
    void move(@Param("post") Long post, @Param("round") int round, @Param("end") Date end, @Param("done") Date done);

    @Select("<script>SELECT r.post_id, r.chapters, r.round, r.round_end, r.done_time, " +
            "(SELECT COUNT(*) FROM relay_passage p WHERE p.post_id = r.post_id AND p.round = r.round AND p.removed = 0 AND p.chosen = 0) AS candidates, " +
            "(SELECT COUNT(*) FROM relay_passage p WHERE p.post_id = r.post_id AND p.chosen = 1 AND p.removed = 0) AS written " +
            "FROM relay r WHERE r.post_id IN <foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Progress> progress(@Param("posts") Collection<Long> posts);

    /** 轮到时间的；还有没人接、板块又封存了的，再等也不会有人写了 */
    @Select("SELECT r.post_id FROM relay r JOIN discuss_post d ON d.id = r.post_id AND d.status <> 0 LEFT JOIN board b ON b.id = d.board_id " +
            "WHERE r.done_time IS NULL AND (r.round_end <= #{now} OR (r.round_end IS NULL AND b.close_time <= #{now})) LIMIT 200")
    List<Long> due(@Param("now") Date now);

    /** 一人一轮只能写一段，由唯一键保证。0 是已经写过了 */
    @Insert("INSERT IGNORE INTO relay_passage (post_id, round, user_id, content, create_time) VALUES (#{post}, #{round}, #{user}, #{content}, #{now})")
    int write(@Param("post") Long post, @Param("round") int round, @Param("user") Long user, @Param("content") String content, @Param("now") Date now);

    @Select(PASSAGE + "WHERE p.id = #{id}")
    Passage passage(@Param("id") Long id);

    @Select(PASSAGE + "WHERE p.post_id = #{post} AND p.round = #{round} AND p.user_id = #{user}")
    Passage mine(@Param("post") Long post, @Param("round") int round, @Param("user") Long user);

    /** 已经接进去的，按顺序 */
    @Select(PASSAGE + "WHERE p.post_id = #{post} AND p.chosen = 1 AND p.removed = 0 ORDER BY p.round")
    List<Passage> story(@Param("post") Long post);

    @Select("<script>" + PASSAGE + "WHERE " + SHOWN + "<if test='newest'>ORDER BY p.id DESC</if><if test='!newest'>ORDER BY votes DESC, p.id</if> LIMIT #{from}, #{size}</script>")
    List<Passage> candidates(@Param("post") Long post, @Param("round") int round, @Param("me") Long me, @Param("newest") boolean newest, @Param("from") int from, @Param("size") int size);

    @Select("<script>SELECT COUNT(*) FROM relay_passage p WHERE " + SHOWN + "</script>")
    int countCandidates(@Param("post") Long post, @Param("round") int round, @Param("me") Long me);

    /** 票最多的，一样多就先写的 */
    @Select(PASSAGE + "WHERE p.post_id = #{post} AND p.round = #{round} AND p.removed = 0 ORDER BY votes DESC, p.id LIMIT 1")
    Passage best(@Param("post") Long post, @Param("round") int round);

    @Update("UPDATE relay_passage SET chosen = 1 WHERE id = #{id}")
    void choose(@Param("id") Long id);

    @Update("UPDATE relay_passage SET removed = 1 WHERE id = #{id}")
    void remove(@Param("id") Long id);

    @Delete("DELETE FROM relay_passage WHERE id = #{id}")
    void withdraw(@Param("id") Long id);

    @Insert("INSERT INTO relay_vote (post_id, round, user_id, passage_id) VALUES (#{post}, #{round}, #{user}, #{passage}) ON DUPLICATE KEY UPDATE passage_id = #{passage}")
    void vote(@Param("post") Long post, @Param("round") int round, @Param("user") Long user, @Param("passage") Long passage);

    @Delete("DELETE FROM relay_vote WHERE post_id = #{post} AND round = #{round} AND user_id = #{user}")
    void unvote(@Param("post") Long post, @Param("round") int round, @Param("user") Long user);

    @Delete("DELETE FROM relay_vote WHERE passage_id = #{passage}")
    void dropVotes(@Param("passage") Long passage);

    @Select("SELECT passage_id FROM relay_vote WHERE post_id = #{post} AND round = #{round} AND user_id = #{user}")
    Long voted(@Param("post") Long post, @Param("round") int round, @Param("user") Long user);

    @Select("SELECT p.user_id, COUNT(*) AS passages FROM relay_passage p JOIN user u ON u.id = p.user_id AND u.status <> 0 " +
            "WHERE p.post_id = #{post} AND p.chosen = 1 AND p.removed = 0 GROUP BY p.user_id")
    List<Share> contributors(@Param("post") Long post);
}
