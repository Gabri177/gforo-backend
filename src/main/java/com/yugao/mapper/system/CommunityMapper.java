package com.yugao.mapper.system;

import com.yugao.domain.comment.Comment;
import com.yugao.domain.user.User;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.Collection;
import java.util.Date;
import java.util.List;

/** 拉黑、关注、收藏、最近回复和搜回复。都是没有实体类的小表或跨表的查询。 */
@Mapper
public interface CommunityMapper {

    // —— 拉黑
    @Insert("INSERT IGNORE INTO user_block (user_id, blocked_id) VALUES (#{me}, #{other})")
    int block(@Param("me") Long me, @Param("other") Long other);

    @Delete("DELETE FROM user_block WHERE user_id = #{me} AND blocked_id = #{other}")
    int unblock(@Param("me") Long me, @Param("other") Long other);

    @Select("SELECT EXISTS(SELECT 1 FROM user_block WHERE user_id = #{me} AND blocked_id = #{other})")
    boolean hasBlocked(@Param("me") Long me, @Param("other") Long other);

    @Select("SELECT blocked_id FROM user_block WHERE user_id = #{me} ORDER BY create_time DESC, blocked_id DESC")
    List<Long> blockedIds(@Param("me") Long me);

    // —— 关注
    @Insert("INSERT IGNORE INTO user_follow (user_id, followed_id) VALUES (#{me}, #{other})")
    int follow(@Param("me") Long me, @Param("other") Long other);

    @Delete("DELETE FROM user_follow WHERE user_id = #{me} AND followed_id = #{other}")
    int unfollow(@Param("me") Long me, @Param("other") Long other);

    @Select("SELECT EXISTS(SELECT 1 FROM user_follow WHERE user_id = #{me} AND followed_id = #{other})")
    boolean isFollowing(@Param("me") Long me, @Param("other") Long other);

    @Select("SELECT COUNT(*) FROM user_follow f JOIN user u ON u.id = f.followed_id WHERE f.user_id = #{user}")
    long countFollowing(@Param("user") Long user);

    @Select("SELECT COUNT(*) FROM user_follow f JOIN user u ON u.id = f.user_id WHERE f.followed_id = #{user}")
    long countFollowers(@Param("user") Long user);

    @Select("SELECT f.followed_id FROM user_follow f JOIN user u ON u.id = f.followed_id WHERE f.user_id = #{user} " +
            "ORDER BY f.create_time DESC, f.followed_id DESC LIMIT #{offset}, #{size}")
    List<Long> following(@Param("user") Long user, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT f.user_id FROM user_follow f JOIN user u ON u.id = f.user_id WHERE f.followed_id = #{user} " +
            "ORDER BY f.create_time DESC, f.user_id DESC LIMIT #{offset}, #{size}")
    List<Long> followers(@Param("user") Long user, @Param("offset") int offset, @Param("size") int size);

    // discuss_post.user_id 是文字列，转成一样的类型才用得上索引
    String FOLLOWED_POSTS = "FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1 " +
            "WHERE p.status <> 0 AND (NOT #{onlyFriends} AND p.board_id IN (SELECT w.board_id FROM board_follow w WHERE w.user_id = #{me}) " +
            "OR NOT #{onlyFriends} AND p.id IN (SELECT tu.entity_id FROM topic_follow tf JOIN topic_use tu ON tu.topic_id = tf.topic_id AND tu.entity_type = 1 WHERE tf.user_id = #{me}) " +
            // 关注的人在匿名板块发了帖，不能说是因为关注了这个人才看到的
            "OR b.anonymous = 0 AND p.user_id IN (SELECT CONVERT(f.followed_id, CHAR) COLLATE utf8mb4_0900_ai_ci " +
            "FROM user_follow f WHERE f.user_id = #{me} AND (NOT #{onlyFriends} OR EXISTS(SELECT 1 FROM user_follow h WHERE h.user_id = f.followed_id AND h.followed_id = #{me})))) ";

    @Select("SELECT p.id " + FOLLOWED_POSTS + "ORDER BY p.create_time DESC, p.id DESC LIMIT #{offset}, #{size}")
    List<Long> followedPostIds(@Param("me") Long me, @Param("onlyFriends") boolean onlyFriends, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) " + FOLLOWED_POSTS)
    long countFollowedPosts(@Param("me") Long me, @Param("onlyFriends") boolean onlyFriends);

    // —— 关注板块
    @Insert("INSERT IGNORE INTO board_follow (user_id, board_id) VALUES (#{me}, #{board})")
    int followBoard(@Param("me") Long me, @Param("board") Long board);

    @Delete("DELETE FROM board_follow WHERE user_id = #{me} AND board_id = #{board}")
    int unfollowBoard(@Param("me") Long me, @Param("board") Long board);

    @Select("SELECT f.board_id FROM board_follow f JOIN board b ON b.id = f.board_id AND b.status = 1 WHERE f.user_id = #{me} ORDER BY f.create_time DESC, f.board_id DESC")
    List<Long> followedBoards(@Param("me") Long me);

    @Select("SELECT COUNT(*) FROM board_follow f JOIN user u ON u.id = f.user_id AND u.status <> 0 WHERE f.board_id = #{board}")
    long countBoardFollowers(@Param("board") Long board);

    // —— 收藏
    /** 已经收藏过的，改成现在选的提醒方式 */
    @Insert("INSERT INTO post_favorite (user_id, post_id, only_author) VALUES (#{me}, #{post}, #{onlyAuthor}) ON DUPLICATE KEY UPDATE only_author = #{onlyAuthor}")
    int favorite(@Param("me") Long me, @Param("post") Long post, @Param("onlyAuthor") boolean onlyAuthor);

    /** 没收藏是 null，收藏了就是要不要只提醒楼主的更新 */
    @Select("SELECT only_author FROM post_favorite WHERE user_id = #{me} AND post_id = #{post}")
    Boolean favoriteOnlyAuthor(@Param("me") Long me, @Param("post") Long post);

    @Delete("DELETE FROM post_favorite WHERE user_id = #{me} AND post_id = #{post}")
    int unfavorite(@Param("me") Long me, @Param("post") Long post);

    @Select("SELECT EXISTS(SELECT 1 FROM post_favorite WHERE user_id = #{me} AND post_id = #{post})")
    boolean isFavorite(@Param("me") Long me, @Param("post") Long post);

    String FAVORITES = "FROM post_favorite f JOIN discuss_post p ON p.id = f.post_id AND p.status <> 0 WHERE f.user_id = #{me} ";

    @Select("SELECT f.post_id " + FAVORITES + "ORDER BY f.create_time DESC, f.id DESC LIMIT #{offset}, #{size}")
    List<Long> favoriteIds(@Param("me") Long me, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) " + FAVORITES)
    long countFavorites(@Param("me") Long me);

    /** 上一条“有新回复”还没读的，合并进去：换成最新的那条回复，数字加一。 */
    @Update("""
            <script>
            UPDATE post_favorite f
            JOIN notification n ON n.id = f.notice_id AND n.status = 1
            LEFT JOIN notification_read r ON r.notification_id = n.id AND r.user_id = f.user_id
            SET n.sender_id = #{sender}, n.entity_id = #{comment}, n.create_time = #{now},
                n.content = CAST(n.content AS UNSIGNED) + 1
            WHERE f.post_id = #{post} AND r.notification_id IS NULL AND (f.only_author = 0 OR #{byAuthor})
              AND f.user_id NOT IN <foreach collection="skip" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND (f.user_id NOT IN (SELECT b.user_id FROM user_block b WHERE b.blocked_id = #{sender})
                OR EXISTS (SELECT 1 FROM discuss_post p JOIN board o ON o.id = p.board_id AND o.anonymous = 1 WHERE p.id = #{post}))
            </script>
            """)
    int mergeFavoriteNotices(@Param("post") Long post, @Param("comment") Long comment, @Param("sender") Long sender,
                             @Param("skip") Collection<Long> skip, @Param("now") Date now, @Param("byAuthor") boolean byAuthor);

    /** 要新发一条“有新回复”的人。 */
    @Select("""
            <script>
            SELECT f.user_id FROM post_favorite f
            LEFT JOIN notification n ON n.id = f.notice_id AND n.status = 1
            LEFT JOIN notification_read r ON r.notification_id = n.id AND r.user_id = f.user_id
            WHERE f.post_id = #{post} AND (n.id IS NULL OR r.notification_id IS NOT NULL) AND (f.only_author = 0 OR #{byAuthor})
              AND f.user_id NOT IN <foreach collection="skip" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND (f.user_id NOT IN (SELECT b.user_id FROM user_block b WHERE b.blocked_id = #{sender})
                OR EXISTS (SELECT 1 FROM discuss_post p JOIN board o ON o.id = p.board_id AND o.anonymous = 1 WHERE p.id = #{post}))
            </script>
            """)
    List<Long> favoriteUsersToNotify(@Param("post") Long post, @Param("sender") Long sender, @Param("skip") Collection<Long> skip, @Param("byAuthor") boolean byAuthor);

    @Update("UPDATE post_favorite SET notice_id = #{notice} WHERE user_id = #{user} AND post_id = #{post}")
    int setFavoriteNotice(@Param("user") Long user, @Param("post") Long post, @Param("notice") Long notice);

    // —— 最近回复
    String LAST_REPLY = "UPDATE discuss_post p SET p.last_reply_time = GREATEST(p.create_time, COALESCE((SELECT MAX(c.create_time) " +
            "FROM comment c WHERE c.post_id = p.id AND c.status <> 0), p.create_time)), p.last_reply_user_id = (SELECT c.user_id " +
            "FROM comment c WHERE c.post_id = p.id AND c.status <> 0 ORDER BY c.create_time DESC, c.id DESC LIMIT 1) ";

    @Update(LAST_REPLY + "WHERE p.id = #{post}")
    int refreshLastReply(@Param("post") Long post);

    @Update(LAST_REPLY + "WHERE p.id = (SELECT x.post_id FROM comment x WHERE x.id = #{comment})")
    int refreshLastReplyOf(@Param("comment") Long comment);

    // —— 搜回复
    String MATCHED = "FROM comment c JOIN discuss_post p ON p.id = c.post_id AND p.status <> 0 " +
            "JOIN board b ON b.id = p.board_id AND b.status = 1 " +
            "WHERE c.status <> 0 AND c.content LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!' ";

    @Select("SELECT c.id, c.user_id, c.content, c.create_time, c.post_id " + MATCHED +
            "ORDER BY c.create_time DESC, c.id DESC LIMIT #{offset}, #{size}")
    List<Comment> searchComments(@Param("keyword") String keyword, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) " + MATCHED)
    long countComments(@Param("keyword") String keyword);

    // —— @人
    @Select("<script>SELECT * FROM user WHERE username IN " +
            "<foreach collection='names' item='n' open='(' separator=',' close=')'>#{n}</foreach></script>")
    List<User> usersByNames(@Param("names") Collection<String> names);

    // —— 引用帖子
    @Select("<script>SELECT DISTINCT p.user_id FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.status = 1 WHERE p.status &lt;&gt; 0 AND p.id IN " +
            "<foreach collection='posts' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Long> postAuthors(@Param("posts") Collection<Long> posts);

    /** 这条内容已经因为 @ 和引用提醒过几个人。 */
    @Select("SELECT COUNT(*) FROM notification WHERE sender_id = #{sender} AND entity_type = #{type} AND entity_id = #{entity} AND type IN (8, 10)")
    int countTold(@Param("sender") Long sender, @Param("type") Integer type, @Param("entity") Long entity);
}
