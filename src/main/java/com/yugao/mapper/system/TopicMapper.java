package com.yugao.mapper.system;

import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.vo.post.TopicVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.Date;
import java.util.List;

/** 话题和用到话题的帖子、回复。删掉的、板块关了的都不算。 */
@Mapper
public interface TopicMapper {

    @Insert("INSERT IGNORE INTO topic (name, name_key) VALUES (#{name}, #{key})")
    int add(@Param("name") String name, @Param("key") String key);

    @Select("SELECT id FROM topic WHERE name_key = #{key}")
    Long idOf(@Param("key") String key);

    @Select("SELECT t.name_key FROM topic_use u JOIN topic t ON t.id = u.topic_id WHERE u.entity_type = #{type} AND u.entity_id = #{entity}")
    List<String> keysOf(@Param("type") int type, @Param("entity") Long entity);

    @Insert("INSERT IGNORE INTO topic_use (topic_id, entity_type, entity_id, user_id, create_time) VALUES (#{topic}, #{type}, #{entity}, #{user}, #{time})")
    int use(@Param("topic") Long topic, @Param("type") int type, @Param("entity") Long entity, @Param("user") Long user, @Param("time") Date time);

    @Delete("<script>DELETE FROM topic_use WHERE entity_type = #{type} AND entity_id = #{entity} AND topic_id IN " +
            "(SELECT id FROM topic WHERE name_key IN <foreach collection='keys' item='k' open='(' separator=',' close=')'>#{k}</foreach>)</script>")
    int drop(@Param("type") int type, @Param("entity") Long entity, @Param("keys") Collection<String> keys);

    /** 看得到的每一次使用。 */
    String VISIBLE = "FROM topic t JOIN topic_use u ON u.topic_id = t.id " +
            "LEFT JOIN comment c ON u.entity_type = 2 AND c.id = u.entity_id AND c.status <> 0 " +
            "JOIN discuss_post p ON p.id = IF(u.entity_type = 1, u.entity_id, c.post_id) AND p.status <> 0 " +
            "JOIN board b ON b.id = p.board_id AND b.status = 1 ";
    String COUNTED = "SELECT t.name, SUM(u.entity_type = 1) AS posts, SUM(u.entity_type = 2) AS replies ";

    /** 最近用的人最多的，一个人刷很多条也只算一个人。 */
    @Select(COUNTED + VISIBLE + "WHERE u.create_time > #{since} GROUP BY t.id, t.name " +
            "ORDER BY COUNT(DISTINCT u.user_id) DESC, COUNT(*) DESC, MAX(u.create_time) DESC, t.id DESC LIMIT #{size}")
    List<TopicVO> hot(@Param("since") Date since, @Param("size") int size);

    /** 名字里有这几个字的：一模一样的最前，开头一样的其次，再看用的人多不多。keyword 里的 !、%、_ 已经转义。 */
    @Select(COUNTED + VISIBLE + "WHERE t.name_key LIKE CONCAT('%', #{escaped}, '%') ESCAPE '!' GROUP BY t.id, t.name, t.name_key " +
            "ORDER BY t.name_key = #{key} DESC, t.name_key LIKE CONCAT(#{escaped}, '%') ESCAPE '!' DESC, COUNT(DISTINCT u.user_id) DESC, COUNT(*) DESC, t.id DESC LIMIT #{size}")
    List<TopicVO> find(@Param("key") String key, @Param("escaped") String escaped, @Param("size") int size);

    @Select(COUNTED + VISIBLE + "WHERE t.name_key = #{key} GROUP BY t.id, t.name")
    TopicVO get(@Param("key") String key);

    @Select("SELECT p.* FROM topic t JOIN topic_use u ON u.topic_id = t.id AND u.entity_type = 1 JOIN discuss_post p ON p.id = u.entity_id AND p.status <> 0 " +
            "JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE t.name_key = #{key} ORDER BY p.create_time DESC, p.id DESC LIMIT #{offset}, #{size}")
    List<DiscussPost> posts(@Param("key") String key, @Param("offset") long offset, @Param("size") int size);

    @Select("SELECT c.id, c.user_id, c.content, c.create_time, c.post_id FROM topic t JOIN topic_use u ON u.topic_id = t.id AND u.entity_type = 2 " +
            "JOIN comment c ON c.id = u.entity_id AND c.status <> 0 JOIN discuss_post p ON p.id = c.post_id AND p.status <> 0 " +
            "JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE t.name_key = #{key} ORDER BY c.create_time DESC, c.id DESC LIMIT #{offset}, #{size}")
    List<Comment> replies(@Param("key") String key, @Param("offset") long offset, @Param("size") int size);

    // —— 关注话题
    @Insert("INSERT IGNORE INTO topic_follow (user_id, topic_id) VALUES (#{me}, #{topic})")
    int follow(@Param("me") Long me, @Param("topic") Long topic);

    @Delete("DELETE FROM topic_follow WHERE user_id = #{me} AND topic_id = (SELECT id FROM topic WHERE name_key = #{key})")
    int unfollow(@Param("me") Long me, @Param("key") String key);

    @Select("SELECT EXISTS(SELECT 1 FROM topic_follow f JOIN topic t ON t.id = f.topic_id WHERE f.user_id = #{me} AND t.name_key = #{key})")
    boolean follows(@Param("me") Long me, @Param("key") String key);

    /** 我关注的话题，最近关注的在前 */
    @Select("SELECT t.name, COALESCE(SUM(p.id IS NOT NULL AND u.entity_type = 1), 0) AS posts, COALESCE(SUM(p.id IS NOT NULL AND u.entity_type = 2), 0) AS replies " +
            "FROM topic_follow f JOIN topic t ON t.id = f.topic_id LEFT JOIN topic_use u ON u.topic_id = t.id " +
            "LEFT JOIN comment c ON u.entity_type = 2 AND c.id = u.entity_id AND c.status <> 0 " +
            "LEFT JOIN (discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1) ON p.id = IF(u.entity_type = 1, u.entity_id, c.post_id) AND p.status <> 0 " +
            "WHERE f.user_id = #{me} GROUP BY t.id, t.name, f.create_time ORDER BY f.create_time DESC, t.id DESC LIMIT 200")
    List<TopicVO> followed(@Param("me") Long me);
}
