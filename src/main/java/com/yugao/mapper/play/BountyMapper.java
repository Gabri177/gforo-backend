package com.yugao.mapper.play;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.play.PostBounty;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

@Mapper
public interface BountyMapper extends BaseMapper<PostBounty> {

    record Answer(Long id, Long userId) {}

    /** 采纳、到期、删帖和恢复都先锁住这一行，所以砖只会动一次 */
    @Select("SELECT * FROM post_bounty WHERE post_id = #{post} FOR UPDATE")
    PostBounty lock(@Param("post") Long post);

    /** 能得到砖的回复，先发的在前：不是楼主自己写的，看得到，对方的账号也还能用。one 是 null 时查整个帖子。 */
    @Select("""
        <script>
        SELECT c.id, c.user_id FROM comment c JOIN user u ON u.id = c.user_id AND u.status = 1
        WHERE c.post_id = #{post} AND c.status != 0 AND c.user_id != #{author}
        <if test="one != null">AND c.id = #{one}</if>
        AND (c.entity_type != 2 OR EXISTS (SELECT 1 FROM comment f WHERE f.id = c.entity_id AND f.status != 0))
        ORDER BY c.create_time, c.id
        </script>
    """)
    List<Answer> answers(@Param("post") Long post, @Param("author") Long author, @Param("one") Long one);

    /** 有几条别人的回复，给楼主看个数 */
    @Select("SELECT COUNT(*) FROM comment WHERE post_id = #{post} AND status != 0 AND user_id != #{author}")
    long countAnswers(@Param("post") Long post, @Param("author") Long author);

    /** 该了结的：到期了，或者帖子已经不在了（平时删帖时就了结，这里是补上漏掉的） */
    @Select("""
        SELECT b.post_id FROM post_bounty b LEFT JOIN discuss_post p ON p.id = b.post_id
        WHERE b.status = 'OPEN' AND (b.deadline <= #{now} OR p.id IS NULL OR p.status = 0) LIMIT 200
    """)
    List<Long> due(@Param("now") Date now);
}
