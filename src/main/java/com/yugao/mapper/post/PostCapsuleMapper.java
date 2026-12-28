package com.yugao.mapper.post;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.post.PostCapsule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;
import java.util.List;

@Mapper
public interface PostCapsuleMapper extends BaseMapper<PostCapsule> {

    @Select("SELECT id FROM post_capsule WHERE status = 'BURIED' AND open_time <= #{now} ORDER BY open_time, id LIMIT 200")
    List<Long> due(@Param("now") Date now);

    /** 抢到才能打开，几台后端同时在跑也只会有一台打开 */
    @Update("UPDATE post_capsule SET status = 'OPENED' WHERE id = #{id} AND status = 'BURIED'")
    int take(@Param("id") Long id);

    @Update("UPDATE post_capsule SET status = #{status}, post_id = #{post}, open_time = #{open} WHERE id = #{id}")
    int settle(@Param("id") Long id, @Param("status") String status, @Param("post") Long post, @Param("open") Date open);
}
