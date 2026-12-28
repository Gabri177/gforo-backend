package com.yugao.mapper.friend;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;

/** 互相关注的就是好友，所以都从 user_follow 里算，不另外存一份。 */
@Mapper
public interface FriendMapper {

    record Since(Long userId, Date since) {}

    record Privacy(boolean friendsOnly, boolean showOnline) {}

    /** 好友发的帖子（post 是 true）或回复 */
    record Activity(boolean post, Long id, Long postId, Long userId, Date createTime) {}

    @Select("SELECT COUNT(*) = 2 FROM user_follow WHERE (user_id = #{one} AND followed_id = #{other}) OR (user_id = #{other} AND followed_id = #{one})")
    boolean areFriends(@Param("one") Long one, @Param("other") Long other);

    /** f 是我关注了对方，b 是对方也关注了我 */
    String FRIENDS = "FROM user_follow f JOIN user_follow b ON b.user_id = f.followed_id AND b.followed_id = f.user_id " +
            "JOIN user u ON u.id = f.followed_id AND u.status <> 0 WHERE f.user_id = #{me} ";
    String NAMED = "AND (#{name} = '' OR u.username LIKE CONCAT('%', #{name}, '%') ESCAPE '!' OR u.nickname LIKE CONCAT('%', #{name}, '%') ESCAPE '!') ";

    @Select("SELECT f.followed_id AS user_id, GREATEST(f.create_time, b.create_time) AS since " + FRIENDS + NAMED +
            "ORDER BY since DESC, f.followed_id DESC LIMIT #{offset}, #{size}")
    List<Since> friends(@Param("me") Long me, @Param("name") String name, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) " + FRIENDS + NAMED)
    long countFriends(@Param("me") Long me, @Param("name") String name);

    /** 愿意让好友看到在不在线的好友 */
    @Select("SELECT f.followed_id " + FRIENDS + "AND EXISTS(SELECT 1 FROM user_privacy v WHERE v.user_id = f.followed_id AND v.show_online = 1) LIMIT 1000")
    List<Long> visibleFriends(@Param("me") Long me);

    @Select("<script>SELECT user_id FROM user_privacy WHERE show_online = 1 AND user_id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    Set<Long> showing(@Param("ids") Collection<Long> ids);

    /** 关注了我，我还没有关注的人 */
    String WAITING = "FROM user_follow f JOIN user u ON u.id = f.user_id AND u.status = 1 WHERE f.followed_id = #{me} " +
            "AND NOT EXISTS(SELECT 1 FROM user_follow b WHERE b.user_id = #{me} AND b.followed_id = f.user_id) ";

    @Select("SELECT f.user_id, f.create_time AS since " + WAITING + "ORDER BY f.create_time DESC, f.user_id DESC LIMIT #{offset}, #{size}")
    List<Since> waiting(@Param("me") Long me, @Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) " + WAITING)
    long countWaiting(@Param("me") Long me);

    // discuss_post.user_id 是文字列，转成一样的类型才用得上索引
    String FRIEND_IDS = "FROM user_follow f JOIN user_follow b ON b.user_id = f.followed_id AND b.followed_id = f.user_id WHERE f.user_id = #{me}";
    String FRIENDS_AS_TEXT = "SELECT CONVERT(f.followed_id, CHAR) COLLATE utf8mb4_0900_ai_ci " + FRIEND_IDS;

    /** 好友最近发的。匿名板块里的不能出现在这里，不然就知道是谁写的了。most 是两种各取多少，offset + size 就够 */
    @Select("SELECT * FROM (" +
            "(SELECT 1 AS post, p.id, p.id AS post_id, CAST(p.user_id AS SIGNED) AS user_id, p.create_time FROM discuss_post p " +
            "JOIN board d ON d.id = p.board_id AND d.status = 1 AND d.anonymous = 0 " +
            "WHERE p.status <> 0 AND p.user_id IN (" + FRIENDS_AS_TEXT + ") ORDER BY p.create_time DESC, p.id DESC LIMIT #{most}) UNION ALL " +
            "(SELECT 0, c.id, c.post_id, c.user_id, c.create_time FROM comment c JOIN discuss_post p ON p.id = c.post_id AND p.status <> 0 " +
            "JOIN board d ON d.id = p.board_id AND d.status = 1 AND d.anonymous = 0 " +
            "WHERE c.status <> 0 AND c.user_id IN (SELECT f.followed_id " + FRIEND_IDS + ") ORDER BY c.create_time DESC, c.id DESC LIMIT #{most})" +
            ") x ORDER BY create_time DESC, post DESC, id DESC LIMIT #{offset}, #{size}")
    List<Activity> activity(@Param("me") Long me, @Param("offset") int offset, @Param("size") int size, @Param("most") int most);

    // —— 每个人自己的选择
    @Select("SELECT friends_only, show_online FROM user_privacy WHERE user_id = #{user}")
    Privacy privacy(@Param("user") Long user);

    @Insert("INSERT INTO user_privacy (user_id, friends_only, show_online) VALUES (#{user}, #{p.friendsOnly}, #{p.showOnline}) " +
            "ON DUPLICATE KEY UPDATE friends_only = VALUES(friends_only), show_online = VALUES(show_online)")
    int savePrivacy(@Param("user") Long user, @Param("p") Privacy privacy);

    /** 对方只收好友的私信，而我不是好友，对方也没有给我写过 */
    @Select("SELECT EXISTS(SELECT 1 FROM user_privacy WHERE user_id = #{to} AND friends_only = 1) " +
            "AND (SELECT COUNT(*) FROM user_follow WHERE (user_id = #{from} AND followed_id = #{to}) OR (user_id = #{to} AND followed_id = #{from})) < 2 " +
            "AND NOT EXISTS(SELECT 1 FROM private_message WHERE sender_id = #{to} AND receiver_id = #{from})")
    boolean refuses(@Param("to") Long to, @Param("from") Long from);
}
