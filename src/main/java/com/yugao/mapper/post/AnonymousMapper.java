package com.yugao.mapper.post;

import org.apache.ibatis.annotations.*;

import java.util.Collection;
import java.util.List;

@Mapper
public interface AnonymousMapper {

    record Alias(Long postId, Long userId, Integer alias) {}

    record Kind(Long id, Boolean anonymous) {}

    @Select("SELECT id FROM board WHERE anonymous = 1")
    List<Long> boards();

    @Select("SELECT EXISTS(SELECT 1 FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.anonymous = 1 WHERE p.id = #{post})")
    boolean hides(@Param("post") Long post);

    @Select("SELECT EXISTS(SELECT 1 FROM comment c JOIN discuss_post p ON p.id = c.post_id JOIN board b ON b.id = p.board_id AND b.anonymous = 1 WHERE c.id = #{reply})")
    boolean hidesReply(@Param("reply") Long reply);

    /** 这些帖子里，不在匿名板块的。删掉的也查，查不到的就是不知道 */
    @Select("<script>SELECT p.id, b.anonymous FROM discuss_post p LEFT JOIN board b ON b.id = p.board_id WHERE p.id IN " +
            "<foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Kind> kinds(@Param("posts") Collection<Long> posts);

    /** 公开的数字里不算匿名板块，不然看着它变，就知道是谁写的。discuss_post.user_id 是文字列 */
    @Select("SELECT COUNT(*) FROM discuss_post p LEFT JOIN board b ON b.id = p.board_id WHERE p.user_id = CAST(#{user} AS CHAR) AND p.status <> 0 AND IFNULL(b.anonymous, 0) = 0")
    long openPosts(@Param("user") Long user);

    @Select("SELECT COUNT(*) FROM comment c LEFT JOIN discuss_post p ON p.id = c.post_id LEFT JOIN board b ON b.id = p.board_id WHERE c.user_id = #{user} AND c.status <> 0 AND IFNULL(b.anonymous, 0) = 0")
    long openReplies(@Param("user") Long user);

    /** 已经有代号，或者这个代号别人用了，就返回 0 */
    @Insert("INSERT IGNORE INTO anonymous_alias (post_id, user_id, alias) VALUES (#{post}, #{user}, #{alias})")
    int give(@Param("post") Long post, @Param("user") Long user, @Param("alias") int alias);

    @Select("SELECT COUNT(*) FROM anonymous_alias WHERE post_id = #{post} AND user_id = #{user}")
    int has(@Param("post") Long post, @Param("user") Long user);

    @Select("<script>SELECT post_id, user_id, alias FROM anonymous_alias WHERE post_id IN " +
            "<foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Alias> aliases(@Param("posts") Collection<Long> posts);
}
