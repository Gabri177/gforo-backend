package com.yugao.mapper.title;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.title.Title;
import com.yugao.vo.file.NextFileLevelVO;
import com.yugao.vo.title.ManagedTitleVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TitleMapper extends BaseMapper<Title> {

    @Select("""
    SELECT t.*
    FROM title t
    INNER JOIN user u ON u.title_id = t.id
    WHERE u.id = #{userId}
    """)
    Title selectTitleByUserId(@Param("userId") Long userId);

    /** 管理员发的在前，新建的在最上面；等级称号按经验从低到高 */
    @Select("""
    SELECT t.id, t.name, t.description, t.condition_type, t.condition_value, t.icon_url, t.effect, t.file_mb, t.buildin,
           (SELECT COUNT(*) FROM user_title ut JOIN user u ON u.id = ut.user_id AND u.status <> 0 WHERE ut.title_id = t.id) AS holders
    FROM title t
    ORDER BY t.condition_type = 'exp', IF(t.condition_type = 'exp', t.condition_value, -t.id)
    """)
    List<ManagedTitleVO> selectAllWithHolders();

    /** 这个人有的称号里，单个文件最大能传多少 MB；都没写就是 null */
    @Select("SELECT MAX(t.file_mb) FROM user_title ut JOIN title t ON t.id = ut.title_id WHERE ut.user_id = #{userId}")
    Integer selectFileMb(@Param("userId") Long userId);

    /** 再升到哪一级，能传的文件会比 fileMb 大。exp 是还差多少经验 */
    @Select("""
    SELECT t.name, t.file_mb, t.condition_value - u.exp_points AS exp
    FROM title t JOIN user u ON u.id = #{userId}
    WHERE t.condition_type = 'exp' AND t.file_mb > #{fileMb} AND t.condition_value > u.exp_points
    ORDER BY t.condition_value LIMIT 1
    """)
    NextFileLevelVO selectNextFileLevel(@Param("userId") Long userId, @Param("fileMb") long fileMb);

}
