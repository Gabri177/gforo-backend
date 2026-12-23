package com.yugao.mapper.layout;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.layout.Carousel;
import com.yugao.domain.layout.CarouselPost;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

@Mapper
public interface CarouselMapper extends BaseMapper<Carousel> {

    @Select("SELECT * FROM carousel ORDER BY sort_order, id DESC")
    List<Carousel> inOrder();

    @Select("SELECT COALESCE(MIN(sort_order), 1) - 1 FROM carousel")
    int beforeFirst();

    @Update("UPDATE carousel SET sort_order = #{sort} WHERE id = #{id}")
    void place(@Param("id") Long id, @Param("sort") int sort);

    @Select("SELECT carousel_id, post_id FROM carousel_post ORDER BY carousel_id, sort_order")
    List<CarouselPost> links();

    @Delete("DELETE FROM carousel_post WHERE carousel_id = #{id}")
    void unlink(@Param("id") Long id);

    @Insert("INSERT INTO carousel_post(carousel_id, post_id, sort_order) VALUES(#{id}, #{postId}, #{sort})")
    void link(@Param("id") Long id, @Param("postId") Long postId, @Param("sort") int sort);
}
