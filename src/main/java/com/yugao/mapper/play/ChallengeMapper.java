package com.yugao.mapper.play;

import org.apache.ibatis.annotations.*;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface ChallengeMapper {

    record Challenge(Long postId, String goal, int days, int size, int teams) {}

    /** @param checkIns 全队一共打了多少次；today 是今天打了的人数 */
    record Team(Long id, Long postId, int number, int size, int members, LocalDate startDate, LocalDate lastJoin, LocalDate endDate, boolean done, int checkIns, int today) {}

    record Member(Long teamId, Long userId, boolean finished) {}

    record CheckIn(Long userId, LocalDate day, String note) {}

    /** @param people 正在参加的人；finished 是坚持下来过的人次 */
    record Totals(Long postId, String goal, int days, int size, int people, int finished) {}

    String TEAM = "SELECT t.id, t.post_id, t.number, t.size, t.members, t.start_date, t.last_join, t.end_date, t.done, " +
            "(SELECT COUNT(*) FROM challenge_check_in c WHERE c.team_id = t.id) AS check_ins, " +
            "(SELECT COUNT(*) FROM challenge_check_in c WHERE c.team_id = t.id AND c.day = #{today}) AS today FROM challenge_team t ";
    /** 还有位子、现在加入也来得及 */
    String OPEN = "t.done = 0 AND t.members < t.size AND t.last_join >= #{today} ";
    /** 队里有我拉黑的人，或者有人拉黑了我 */
    String UNEASY = "EXISTS (SELECT 1 FROM challenge_member m JOIN user_block b ON (b.user_id = #{me} AND b.blocked_id = m.user_id) OR (b.user_id = m.user_id AND b.blocked_id = #{me}) WHERE m.team_id = t.id) ";

    @Insert("INSERT INTO challenge (post_id, goal, days, size) VALUES (#{post}, #{goal}, #{days}, #{size})")
    void add(@Param("post") Long post, @Param("goal") String goal, @Param("days") int days, @Param("size") int size);

    /** 入队、退队都先锁住这一行，一个一个来，最后一个位子不会坐两个人，两个人同时来也会到同一队 */
    @Select("SELECT post_id, goal, days, size, teams FROM challenge WHERE post_id = #{post} FOR UPDATE")
    Challenge lock(@Param("post") Long post);

    @Select("<script>SELECT c.post_id, c.goal, c.days, c.size, " +
            "(SELECT COUNT(*) FROM challenge_member m WHERE m.post_id = c.post_id AND m.active = 1) AS people, " +
            "(SELECT COUNT(*) FROM challenge_member m WHERE m.post_id = c.post_id AND m.finished = 1) AS finished " +
            "FROM challenge c WHERE c.post_id IN <foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Totals> totals(@Param("posts") Collection<Long> posts);

    @Update("UPDATE challenge SET teams = #{number} WHERE post_id = #{post}")
    void numbered(@Param("post") Long post, @Param("number") int number);

    @Insert("INSERT INTO challenge_team (post_id, number, size, start_date, last_join, end_date) VALUES (#{post}, #{number}, #{size}, #{start}, #{last}, #{end})")
    void addTeam(@Param("post") Long post, @Param("number") int number, @Param("size") int size, @Param("start") LocalDate start, @Param("last") LocalDate last, @Param("end") LocalDate end);

    @Select("SELECT id FROM challenge_team WHERE post_id = #{post} AND number = #{number}")
    Long teamId(@Param("post") Long post, @Param("number") int number);

    @Select(TEAM + "WHERE t.id = #{id}")
    Team team(@Param("id") Long id, @Param("today") LocalDate today);

    @Select("SELECT id FROM challenge_team WHERE id = #{id} FOR UPDATE")
    Long lockTeam(@Param("id") Long id);

    /** 不挑的话去哪一队：今天刚成立的先，不会一来就缺几天；再是人多的，早点坐满 */
    @Select("SELECT t.id FROM challenge_team t WHERE t.post_id = #{post} AND " + OPEN + "AND NOT " + UNEASY + "ORDER BY t.start_date DESC, t.members DESC, t.id LIMIT 1")
    Long anyOpen(@Param("post") Long post, @Param("me") Long me, @Param("today") LocalDate today);

    /** 坐下一个人，0 是没有位子了 */
    @Update("UPDATE challenge_team t SET t.members = t.members + 1 WHERE t.id = #{team} AND t.post_id = #{post} AND " + OPEN + "AND NOT " + UNEASY)
    int sit(@Param("team") Long team, @Param("post") Long post, @Param("me") Long me, @Param("today") LocalDate today);

    /** 一个人在一个帖子里只会同时在一队，由唯一键保证。0 是已经在一队里了 */
    @Insert("INSERT IGNORE INTO challenge_member (team_id, user_id, post_id, join_time) VALUES (#{team}, #{user}, #{post}, #{now})")
    int join(@Param("team") Long team, @Param("user") Long user, @Param("post") Long post, @Param("now") Date now);

    @Select("SELECT team_id FROM challenge_member WHERE post_id = #{post} AND user_id = #{user} AND active = 1")
    Long myTeam(@Param("post") Long post, @Param("user") Long user);

    /** 最近结束的那一队，还没有再参加时给他看结果 */
    @Select("SELECT m.team_id FROM challenge_member m JOIN challenge_team t ON t.id = m.team_id AND t.done = 1 WHERE m.post_id = #{post} AND m.user_id = #{user} ORDER BY t.end_date DESC, t.id DESC LIMIT 1")
    Long lastTeam(@Param("post") Long post, @Param("user") Long user);

    @Delete("DELETE FROM challenge_member WHERE team_id = #{team} AND user_id = #{user} AND active = 1")
    int leave(@Param("team") Long team, @Param("user") Long user);

    @Delete("DELETE FROM challenge_check_in WHERE team_id = #{team} AND user_id = #{user}")
    void forget(@Param("team") Long team, @Param("user") Long user);

    @Update("UPDATE challenge_team SET members = members - 1 WHERE id = #{team}")
    void stand(@Param("team") Long team);

    @Delete("DELETE FROM challenge_team WHERE id = #{team} AND members = 0")
    void dropEmpty(@Param("team") Long team);

    /** 别的队：能加入的在前，再是正在打卡的，结束了的在最后 */
    @Select("<script>" + TEAM + "WHERE t.post_id = #{post} <if test='mine != null'>AND t.id &lt;&gt; #{mine}</if> " +
            "ORDER BY t.done, (t.members &lt; t.size AND t.last_join &gt;= #{today}) DESC, t.start_date DESC, t.members DESC, t.id LIMIT #{from}, #{size}</script>")
    List<Team> teams(@Param("post") Long post, @Param("mine") Long mine, @Param("today") LocalDate today, @Param("from") int from, @Param("size") int size);

    /** 这几队里我不方便去的 */
    @Select("<script>SELECT t.id FROM challenge_team t WHERE t.id IN <foreach collection='teams' item='id' open='(' separator=',' close=')'>#{id}</foreach> AND " + UNEASY + "</script>")
    List<Long> uneasy(@Param("teams") Collection<Long> teams, @Param("me") Long me);

    @Select("<script>SELECT team_id, user_id, finished FROM challenge_member WHERE team_id IN " +
            "<foreach collection='teams' item='id' open='(' separator=',' close=')'>#{id}</foreach> ORDER BY join_time, user_id</script>")
    List<Member> members(@Param("teams") Collection<Long> teams);

    @Select("SELECT user_id, day, note FROM challenge_check_in WHERE team_id = #{team}")
    List<CheckIn> checkIns(@Param("team") Long team);

    /** 一天一次，由主键保证。已经打过就只改那句话，0 或 2 都不是新打的 */
    @Insert("INSERT INTO challenge_check_in (team_id, user_id, day, note) VALUES (#{team}, #{user}, #{day}, #{note}) ON DUPLICATE KEY UPDATE note = IFNULL(#{note}, note)")
    int checkIn(@Param("team") Long team, @Param("user") Long user, @Param("day") LocalDate day, @Param("note") String note);

    @Select("SELECT COUNT(*) FROM challenge_check_in WHERE team_id = #{team} AND user_id = #{user} AND day = #{day}")
    int checkedIn(@Param("team") Long team, @Param("user") Long user, @Param("day") LocalDate day);

    /** 0 是今天已经有人提醒过了 */
    @Insert("INSERT IGNORE INTO challenge_nudge (team_id, user_id, day, from_user) VALUES (#{team}, #{user}, #{day}, #{from})")
    int nudge(@Param("team") Long team, @Param("user") Long user, @Param("day") LocalDate day, @Param("from") Long from);

    @Select("SELECT user_id FROM challenge_nudge WHERE team_id = #{team} AND day = #{day}")
    List<Long> nudged(@Param("team") Long team, @Param("day") LocalDate day);

    @Select("SELECT t.id FROM challenge_team t JOIN discuss_post d ON d.id = t.post_id AND d.status <> 0 WHERE t.done = 0 AND t.end_date < #{today} ORDER BY t.end_date, t.id LIMIT 200")
    List<Long> due(@Param("today") LocalDate today);

    @Update("UPDATE challenge_team SET done = 1 WHERE id = #{team} AND done = 0")
    int end(@Param("team") Long team);

    /** 够天数的算坚持下来了，都不再占着位子，可以再来一次 */
    @Update("UPDATE challenge_member m SET m.active = NULL, m.finished = ((SELECT COUNT(*) FROM challenge_check_in c WHERE c.team_id = m.team_id AND c.user_id = m.user_id) >= #{needed}) WHERE m.team_id = #{team}")
    void settle(@Param("team") Long team, @Param("needed") int needed);

    @Select("SELECT COUNT(*) FROM challenge_member WHERE user_id = #{user} AND finished = 1")
    int finished(@Param("user") Long user);

    @Select("SELECT user_id FROM challenge_member WHERE finished = 1 GROUP BY user_id HAVING COUNT(*) >= #{value}")
    List<Long> finishedOf(@Param("value") int value);
}
