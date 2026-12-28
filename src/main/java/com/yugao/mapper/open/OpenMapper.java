package com.yugao.mapper.open;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.Date;
import java.util.List;

/** 只有开放接口和推送用的查询。 */
@Mapper
public interface OpenMapper {

    record Message(Long id, Long senderId, Long receiverId, String content, Date createTime, String via) {}

    record Conversation(Long otherUserId, Long id, Long senderId, Long receiverId, String content, Date createTime, String via, long unread) {}

    record Reply(Long id, Long postId, Long userId, String content, Date createTime) {}

    // —— 私信
    @Select("SELECT s.other_user_id, m.id, m.sender_id, m.receiver_id, m.content, m.create_time, m.via, " +
            "(SELECT COUNT(*) FROM private_message n WHERE n.session_id = s.session_id AND n.receiver_id = #{me} AND n.is_read = 0) AS unread " +
            "FROM user_chat_session s JOIN private_message m ON m.id = (SELECT MAX(x.id) FROM private_message x WHERE x.session_id = s.session_id) " +
            "WHERE s.user_id = #{me} ORDER BY m.id DESC LIMIT #{offset}, #{size}")
    List<Conversation> conversations(@Param("me") Long me, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) FROM user_chat_session s WHERE s.user_id = #{me} AND EXISTS(SELECT 1 FROM private_message m WHERE m.session_id = s.session_id)")
    long countConversations(@Param("me") Long me);

    @Select("SELECT id, sender_id, receiver_id, content, create_time, via FROM private_message WHERE session_id = #{session} " +
            "AND id < #{before} ORDER BY id DESC LIMIT #{size}")
    List<Message> messages(@Param("session") Long session, @Param("before") long before, @Param("size") int size);

    @Update("UPDATE private_message SET is_read = 1 WHERE session_id = #{session} AND receiver_id = #{me} AND is_read = 0")
    int readMessages(@Param("session") Long session, @Param("me") Long me);

    /** 这层楼前面还有几层。排法要和帖子页一样 */
    @Select("SELECT COUNT(*) FROM comment c JOIN comment f ON f.id = #{floor} WHERE c.entity_type = 0 AND c.entity_id = f.entity_id AND c.status <> 0 " +
            "AND (c.create_time < f.create_time OR c.create_time = f.create_time AND c.id < f.id)")
    int floorsBefore(@Param("floor") Long floor);

    // —— 推送：编号比上次大的
    record Notice(Long id, Date createTime) {}

    @Select("SELECT COALESCE((SELECT MAX(id) FROM notification), 0)")
    long lastNotice();

    @Select("SELECT COALESCE((SELECT MAX(id) FROM private_message), 0)")
    long lastMessage();

    @Select("SELECT COALESCE((SELECT MAX(id) FROM discuss_post), 0)")
    long lastPost();

    @Select("SELECT COALESCE((SELECT MAX(id) FROM comment), 0)")
    long lastReply();

    String NOT_BLOCKED = "NOT EXISTS(SELECT 1 FROM user_block k WHERE k.user_id = #{me} AND k.blocked_id = ";

    /** 拉黑以后，之前发来还没送的也不送了 */
    @Select("SELECT m.id, m.sender_id, m.receiver_id, m.content, m.create_time, m.via FROM private_message m WHERE m.receiver_id = #{me} AND m.id > #{after} " +
            "AND " + NOT_BLOCKED + "m.sender_id) ORDER BY m.id LIMIT #{size}")
    List<Message> newMessages(@Param("me") Long me, @Param("after") long after, @Param("size") int size);

    /** 匿名板块里不看拉黑：不然拉黑一个人，看哪条不见了，就知道是谁写的 */
    String SHOWN = "AND (b.anonymous = 1 OR " + NOT_BLOCKED;

    /** 关注的话题里别人发的新帖 */
    @Select("SELECT DISTINCT p.id FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1 " +
            "JOIN topic_use t ON t.entity_type = 1 AND t.entity_id = p.id JOIN topic_follow f ON f.topic_id = t.topic_id AND f.user_id = #{me} " +
            "WHERE p.id > #{after} AND p.status <> 0 AND p.user_id <> #{me} AND p.create_time <= #{until} " + SHOWN + "p.user_id)) ORDER BY p.id LIMIT #{size}")
    List<Long> newPosts(@Param("me") Long me, @Param("after") long after, @Param("until") Date until, @Param("size") int size);

    /** 关注的帖子、关注的话题里的帖子，别人新写的回复 */
    @Select("SELECT c.id, c.post_id, c.user_id, c.content, c.create_time FROM comment c JOIN discuss_post p ON p.id = c.post_id AND p.status <> 0 " +
            "JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE c.id > #{after} AND c.status <> 0 AND c.user_id <> #{me} AND c.create_time <= #{until} " +
            "AND (EXISTS(SELECT 1 FROM post_favorite v WHERE v.user_id = #{me} AND v.post_id = c.post_id AND (v.only_author = 0 OR p.user_id = c.user_id)) " +
            "OR EXISTS(SELECT 1 FROM topic_use t JOIN topic_follow f ON f.topic_id = t.topic_id AND f.user_id = #{me} WHERE t.entity_type = 1 AND t.entity_id = c.post_id)) " +
            SHOWN + "c.user_id)) ORDER BY c.id LIMIT #{size}")
    List<Reply> newReplies(@Param("me") Long me, @Param("after") long after, @Param("until") Date until, @Param("size") int size);

    String IN_BOARDS = "<foreach collection='boards' item='id' open='(' separator=',' close=')'>#{id}</foreach>", IN_POSTS = "<foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach>";

    /** 正开着的板块、帖子里，这个人看得到的 */
    @Select("<script>SELECT id FROM board b WHERE b.status = 1 AND b.id IN " + IN_BOARDS + "</script>")
    List<Long> openBoards(@Param("boards") Collection<Long> boards);

    @Select("<script>SELECT p.id FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE p.status != 0 AND p.id IN " + IN_POSTS + "</script>")
    List<Long> openPosts(@Param("posts") Collection<Long> posts);

    @Select("<script>SELECT p.id FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE p.id &gt; #{after} AND p.board_id IN " + IN_BOARDS +
            " AND p.status != 0 AND p.user_id != #{me} AND p.create_time &lt;= #{until} " + SHOWN + "p.user_id)) ORDER BY p.id LIMIT #{size}</script>")
    List<Long> newPostsIn(@Param("boards") Collection<Long> boards, @Param("me") Long me, @Param("after") long after, @Param("until") Date until, @Param("size") int size);

    @Select("<script>SELECT c.id, c.post_id, c.user_id, c.content, c.create_time FROM comment c JOIN discuss_post p ON p.id = c.post_id AND p.status != 0 " +
            "JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE c.id &gt; #{after} AND c.status != 0 AND c.user_id != #{me} AND c.create_time &lt;= #{until} AND (" +
            "<if test='!posts.isEmpty()'>c.post_id IN " + IN_POSTS + "</if><if test='!posts.isEmpty() and !boards.isEmpty()'> OR </if><if test='!boards.isEmpty()'>p.board_id IN " + IN_BOARDS + "</if>) " +
            SHOWN + "c.user_id)) ORDER BY c.id LIMIT #{size}</script>")
    List<Reply> newRepliesIn(@Param("boards") Collection<Long> boards, @Param("posts") Collection<Long> posts, @Param("me") Long me, @Param("after") long after, @Param("until") Date until, @Param("size") int size);

    /** 时间在上次之后，或者同一秒里编号更大的。收藏的提醒会合并、改时间，所以不能只看编号 */
    @Select("SELECT id, create_time FROM notification WHERE target_id IN (#{me}, 0) AND status <> 0 AND create_time <= #{until} " +
            "AND (create_time > #{time} OR create_time = #{time} AND id > #{after}) ORDER BY create_time, id LIMIT #{size}")
    List<Notice> newNotices(@Param("me") Long me, @Param("time") Date time, @Param("after") long after, @Param("until") Date until, @Param("size") int size);
}
