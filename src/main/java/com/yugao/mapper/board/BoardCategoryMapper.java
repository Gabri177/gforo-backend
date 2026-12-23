package com.yugao.mapper.board;

import com.yugao.domain.board.BoardCategory;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

@Mapper
public interface BoardCategoryMapper extends BaseMapper<BoardCategory> {

    @Select("SELECT * FROM board_category ORDER BY sort, id")
    List<BoardCategory> all();

    @Update("UPDATE board SET category_id = NULL WHERE category_id = #{id}")
    void empty(@Param("id") Long id);
}
