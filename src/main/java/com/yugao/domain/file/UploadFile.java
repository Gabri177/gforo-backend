package com.yugao.domain.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("upload_file")
public class UploadFile {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String fileKey;
    private Long userId;
    private String name;
    private String mime;
    private Long size;
    private Boolean image;
    private Integer width;
    private Integer height;
    private Integer downloads;
    /** 1 正常，0 已删除（磁盘上的内容也删了），2 正在一块一块地传 */
    private Integer status;
    private Date createTime;
}
