package com.yugao.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.file.UploadFile;
import com.yugao.enums.LightEnum;
import com.yugao.vo.file.MediaStatusVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface UploadFileMapper extends BaseMapper<UploadFile> {

    /** 正在传的也算，免得同时开很多个绕过上限 */
    @Select("SELECT COALESCE(SUM(size), 0) FROM upload_file WHERE user_id = #{userId} AND status IN (1, 2)")
    long usedBy(@Param("userId") Long userId);

    /** 自动压缩给这个人省了多少字节 */
    @Select("SELECT COALESCE(SUM(first_size - size), 0) FROM upload_file WHERE user_id = #{userId} AND status = 1 AND first_size > size")
    long savedFor(@Param("userId") Long userId);

    @Update("UPDATE upload_file SET downloads = downloads + 1 WHERE id = #{id}")
    void countDownload(@Param("id") Long id);

    /** 同一块重复收到时，只有一次能算传完 */
    @Update("""
    UPDATE upload_file SET status = 1, create_time = #{createTime}, mime = #{mime}, size = #{size}, width = #{width}, height = #{height}, light = #{light}
    WHERE id = #{id} AND status = 2
    """)
    int finish(UploadFile file);

    /** 算这个人用了多少空间之前先锁住，同一个人的排着队算 */
    @Select("SELECT id FROM user WHERE id = #{userId} FOR UPDATE")
    Long lockOwner(@Param("userId") Long userId);

    /** 等着压的：新传的在前，旧文件在后 */
    @Select("""
    SELECT * FROM upload_file WHERE light IN ('WAITING', 'OLDER') AND status = 1
    ORDER BY light = 'OLDER', id LIMIT #{most}
    """)
    List<UploadFile> selectWaiting(@Param("most") int most);

    /** 记下压的结果。只有还在等的才能改，同一个结果来两遍、或者刚被删掉，都改不动 */
    @Update("""
    UPDATE upload_file SET light = #{light}, light_note = #{lightNote}, light_time = #{lightTime}, version = #{version},
      first_size = #{firstSize}, first_mime = #{firstMime}, name = #{name}, mime = #{mime}, size = #{size},
      width = #{width}, height = #{height}, seconds = #{seconds}, poster = #{poster}, playable = #{playable}
    WHERE id = #{id} AND status = 1 AND light IN ('WAITING', 'OLDER')
    """)
    int updateLight(UploadFile file);

    @Update("UPDATE upload_file SET light = 'LIGHT' WHERE id = #{id} AND light = 'SWITCHED'")
    int finishSwitch(@Param("id") Long id);

    @Update("UPDATE upload_file SET light = 'NONE' WHERE id = #{id} AND light IN ('WAITING', 'OLDER')")
    int putBack(@Param("id") Long id);

    @Update("UPDATE upload_file SET light = 'WAITING', light_note = NULL WHERE id = #{id} AND status = 1 AND light = 'FAILED'")
    int retry(@Param("id") Long id);

    @Select("SELECT COUNT(*) FROM upload_file WHERE light = #{light} AND status = 1")
    long countLight(@Param("light") LightEnum light);

    /** 以前传的、还没压过的图片和视频，正排着的也算 */
    @Select("SELECT COUNT(*) FROM upload_file WHERE light IN ('NONE', 'OLDER') AND status = 1 AND (image = 1 OR mime LIKE 'video/%')")
    long countOlder();

    /** 新一点的先压 */
    @Update("""
    UPDATE upload_file SET light = 'OLDER' WHERE light = 'NONE' AND status = 1 AND (image = 1 OR mime LIKE 'video/%')
    ORDER BY id DESC LIMIT #{most}
    """)
    int markOlder(@Param("most") int most);

    /** 压过的一共省了多少，图片和视频各一行 */
    @Select("""
    SELECT image, COUNT(*) AS count, SUM(first_size) AS `before`, SUM(size) AS `after`
    FROM upload_file WHERE light IN ('SWITCHED', 'LIGHT') AND status = 1 GROUP BY image
    """)
    List<MediaStatusVO.Saved> saved();
}
