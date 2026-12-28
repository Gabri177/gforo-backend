package com.yugao.mapper.token;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.token.AccessToken;
import com.yugao.enums.TokenActionEnum;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface AccessTokenMapper extends BaseMapper<AccessToken> {

    @Select("SELECT * FROM access_token WHERE token_hash = #{hash}")
    AccessToken byHash(@Param("hash") String hash);

    /** 刚刷新掉的，再认几分钟；或者是另外开着的窗口的 */
    @Select("(SELECT * FROM access_token WHERE old_hash = #{hash} AND old_until > #{now}) UNION ALL (SELECT * FROM access_token WHERE window_hash = #{hash} AND window_until > #{now}) LIMIT 1")
    AccessToken byOtherHash(@Param("hash") String hash, @Param("now") Date now);

    /** 自己动手建的。连接的令牌在“连接”页，不在这里 */
    @Select("SELECT * FROM access_token WHERE user_id = #{user} AND connection_id IS NULL ORDER BY id DESC")
    List<AccessToken> of(@Param("user") Long user);

    /** 同一个人同时申请几个时，排着队来，数出来的才准。要在事务里用 */
    @Select("SELECT id FROM user WHERE id = #{user} FOR UPDATE")
    Long queue(@Param("user") Long user);

    @Select("SELECT COUNT(*) FROM access_token WHERE user_id = #{user} AND connection_id IS NULL")
    int count(@Param("user") Long user);

    /** 一直在用的话，隔一分钟才写一次 */
    @Update("UPDATE access_token SET last_used_time = #{now}, last_used_ip = #{ip} WHERE id = #{id} " +
            "AND (last_used_time IS NULL OR last_used_time < #{before} OR last_used_ip IS NULL OR last_used_ip <> #{ip})")
    int used(@Param("id") Long id, @Param("ip") String ip, @Param("now") Date now, @Param("before") Date before);

    // —— 连接的令牌：每条连接一个，刷新时原地换掉
    @Select("SELECT * FROM access_token WHERE connection_id = #{connection}")
    AccessToken ofConnection(@Param("connection") Long connection);

    @Select("<script>SELECT * FROM access_token WHERE connection_id IN <foreach collection='connections' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<AccessToken> ofConnections(@Param("connections") Collection<Long> connections);

    /** oldUntil 是换掉的那个还能用到什么时候，空的是马上不能用。MySQL 从左往右算，所以旧的要写在前面 */
    @Update("UPDATE access_token SET old_until = LEAST(expire_time, #{oldUntil}), old_hash = token_hash, token_hash = #{hash}, hint = #{hint}, expire_time = #{expire}, unused = 1 WHERE connection_id = #{connection}")
    int turn(@Param("connection") Long connection, @Param("hash") String hash, @Param("hint") String hint, @Param("expire") Date expire, @Param("oldUntil") Date oldUntil);

    /** 新给的这一个，头一回有人用 */
    @Update("UPDATE access_token SET unused = 0 WHERE id = #{id} AND token_hash = #{hash}")
    int firstUse(@Param("id") Long id, @Param("hash") String hash);

    /** 给另外开着的窗口的。现在那一对不动 */
    @Update("UPDATE access_token SET window_hash = #{hash}, window_time = #{now}, window_until = #{until} WHERE connection_id = #{connection}")
    int window(@Param("connection") Long connection, @Param("hash") String hash, @Param("now") Date now, @Param("until") Date until);

    @Update("UPDATE access_token SET scopes = #{scopes} WHERE connection_id = #{connection}")
    int scopes(@Param("connection") Long connection, @Param("scopes") String scopes);

    /** 马上不能用。这一行留着，断开以后还看得到它做过什么 */
    @Update("UPDATE access_token SET expire_time = #{now}, old_until = NULL, window_time = NULL, window_until = NULL WHERE connection_id = #{connection}")
    int stop(@Param("connection") Long connection, @Param("now") Date now);

    // —— 做过什么
    record Log(Long id, Long tokenId, TokenActionEnum action, Long targetId, String detail, Date createTime) {}

    @Insert("INSERT INTO access_token_log (token_id, action, target_id, detail, create_time) VALUES (#{token}, #{action}, #{target}, #{detail}, #{now})")
    int log(@Param("token") Long token, @Param("action") TokenActionEnum action, @Param("target") Long target, @Param("detail") String detail, @Param("now") Date now);

    /** 每个令牌最近的几件 */
    @Select("<script>SELECT id, token_id, action, target_id, detail, create_time FROM (SELECT l.*, ROW_NUMBER() OVER (PARTITION BY token_id ORDER BY id DESC) AS n " +
            "FROM access_token_log l WHERE token_id IN <foreach collection='tokens' item='id' open='(' separator=',' close=')'>#{id}</foreach>) x " +
            "WHERE n &lt;= #{size} ORDER BY id DESC</script>")
    List<Log> logs(@Param("tokens") Collection<Long> tokens, @Param("size") int size);

    /** 只留最近的 keep 条 */
    @Delete("DELETE FROM access_token_log WHERE token_id = #{token} AND id < (SELECT id FROM (SELECT id FROM access_token_log WHERE token_id = #{token} ORDER BY id DESC LIMIT #{keep}, 1) old)")
    int trim(@Param("token") Long token, @Param("keep") int keep);

    @Delete("DELETE FROM access_token_log WHERE token_id = #{token}")
    int forget(@Param("token") Long token);
}
