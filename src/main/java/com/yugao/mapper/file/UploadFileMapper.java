package com.yugao.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.file.UploadFile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface UploadFileMapper extends BaseMapper<UploadFile> {

    /** 正在传的也算，免得同时开很多个绕过上限 */
    @Select("SELECT COALESCE(SUM(size), 0) FROM upload_file WHERE user_id = #{userId} AND status IN (1, 2)")
    long usedBy(@Param("userId") Long userId);

    @Update("UPDATE upload_file SET downloads = downloads + 1 WHERE id = #{id}")
    void countDownload(@Param("id") Long id);

    /** 同一块重复收到时，只有一次能算传完 */
    @Update("UPDATE upload_file SET status = 1, create_time = #{now} WHERE id = #{id} AND status = 2")
    int finish(@Param("id") Long id, @Param("now") Date now);
}
