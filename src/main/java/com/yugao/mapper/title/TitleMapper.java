package com.yugao.mapper.title;

import java.util.Collection;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.file.UploadSize;
import com.yugao.domain.title.Title;
import com.yugao.vo.system.UploadSettingsVO;
import com.yugao.vo.title.ManagedTitleVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface TitleMapper extends BaseMapper<Title> {

    record Worn(Long userId, Long titleId) {}

    @Select("<script>SELECT id, title_id FROM user WHERE title_id IS NOT NULL AND id IN " +
            "<foreach collection='users' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Worn> selectWorn(@Param("users") Collection<Long> users);


    @Select("""
    SELECT t.*
    FROM title t
    INNER JOIN user u ON u.title_id = t.id
    WHERE u.id = #{userId}
    """)
    Title selectTitleByUserId(@Param("userId") Long userId);

    /** 管理员发的在前，新建的在最上面；等级称号按经验从低到高 */
    @Select("""
    SELECT t.id, t.name, t.description, t.condition_type, t.condition_value, t.icon_url, t.effect, t.image_mb, t.file_mb, t.space_mb, t.buildin,
           (SELECT COUNT(*) FROM user_title ut JOIN user u ON u.id = ut.user_id AND u.status <> 0 WHERE ut.title_id = t.id) AS holders
    FROM title t
    ORDER BY t.condition_type = 'exp', IF(t.condition_type = 'exp', t.condition_value, -t.id)
    """)
    List<ManagedTitleVO> selectAllWithHolders();

    /** 这个人有的称号里，每一样最大能到多少。一样都没写就是 null */
    @Select("""
    SELECT MAX(t.image_mb) AS image_mb, MAX(t.file_mb) AS file_mb, MAX(t.space_mb) AS space_mb
    FROM user_title ut JOIN title t ON t.id = ut.title_id WHERE ut.user_id = #{userId}
    """)
    UploadSize selectUploadSize(@Param("userId") Long userId);

    /** 还没升到、能传得比 mine 大的等级，从低到高。exp 是还差多少经验 */
    record Ahead(String name, Integer imageMb, Integer fileMb, Integer spaceMb, Long exp) {}

    @Select("""
    SELECT t.name, t.image_mb, t.file_mb, t.space_mb, t.condition_value - u.exp_points AS exp
    FROM title t JOIN user u ON u.id = #{userId}
    WHERE t.condition_type = 'exp' AND t.condition_value > u.exp_points
      AND (t.image_mb > #{mine.imageMb} OR t.file_mb > #{mine.fileMb} OR t.space_mb > #{mine.spaceMb})
    ORDER BY t.condition_value
    """)
    List<Ahead> selectAhead(@Param("userId") Long userId, @Param("mine") UploadSize mine);

    String WITH_LIMITS = """
    SELECT id, name, description, icon_url, effect, condition_type, condition_value, image_mb, file_mb, space_mb
    FROM title ORDER BY condition_type <> 'exp', condition_value, id
    """;

    /** 等级在前，从低到高 */
    @Select(WITH_LIMITS)
    List<Title> selectWithLimits();

    @Select(WITH_LIMITS + " FOR UPDATE")
    List<Title> selectWithLimitsForUpdate();

    /** 空的也写进去。别的地方改称号时碰不到这三列，见 Title */
    @Update("UPDATE title SET image_mb = #{size.imageMb}, file_mb = #{size.fileMb}, space_mb = #{size.spaceMb} WHERE id = #{id}")
    void updateUploadSize(@Param("id") Long id, @Param("size") UploadSize size);

    /**
     * 每个人现在能传多大、改完以后能传多大，只要有一样变少就数上。titles 是 JSON：每个称号的 id、before、after。
     * full 是其中存的东西已经超过新的总空间的。从称号往人那边连，几万人也很快；倒过来连要慢几十倍。
     */
    @Select("""
    SELECT COUNT(*) AS people, COALESCE(SUM(used.bytes > p.space_after * 1048576), 0) AS full
    FROM (
        SELECT u.id,
               LEAST(#{most.imageMb}, GREATEST(#{before.imageMb}, COALESCE(own.image_before, 0))) AS image_before,
               LEAST(#{most.imageMb}, GREATEST(#{after.imageMb}, COALESCE(own.image_after, 0))) AS image_after,
               LEAST(#{most.fileMb}, GREATEST(#{before.fileMb}, COALESCE(own.file_before, 0))) AS file_before,
               LEAST(#{most.fileMb}, GREATEST(#{after.fileMb}, COALESCE(own.file_after, 0))) AS file_after,
               LEAST(#{most.spaceMb}, GREATEST(#{before.spaceMb}, COALESCE(own.space_before, 0))) AS space_before,
               LEAST(#{most.spaceMb}, GREATEST(#{after.spaceMb}, COALESCE(own.space_after, 0))) AS space_after
        FROM user u
        LEFT JOIN (
            SELECT ut.user_id, MAX(t.image_before) AS image_before, MAX(t.image_after) AS image_after, MAX(t.file_before) AS file_before,
                   MAX(t.file_after) AS file_after, MAX(t.space_before) AS space_before, MAX(t.space_after) AS space_after
            FROM JSON_TABLE(#{titles}, '$[*]' COLUMNS (id BIGINT PATH '$.id',
                     image_before INT PATH '$.before.imageMb', file_before INT PATH '$.before.fileMb', space_before INT PATH '$.before.spaceMb',
                     image_after INT PATH '$.after.imageMb', file_after INT PATH '$.after.fileMb', space_after INT PATH '$.after.spaceMb')) t
            JOIN user_title ut ON ut.title_id = t.id
            GROUP BY ut.user_id
        ) own ON own.user_id = u.id
        WHERE u.status <> 0
    ) p
    LEFT JOIN (SELECT user_id, SUM(size) AS bytes FROM upload_file WHERE status IN (1, 2) GROUP BY user_id) used ON used.user_id = p.id
    WHERE p.image_after < p.image_before OR p.file_after < p.file_before OR p.space_after < p.space_before
    """)
    UploadSettingsVO.Effect countLosing(@Param("before") UploadSize before, @Param("after") UploadSize after,
                                        @Param("titles") String titles, @Param("most") UploadSize most);
}
