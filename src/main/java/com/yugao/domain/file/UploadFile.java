package com.yugao.domain.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.LightEnum;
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
    /** 现在给人看的是哪一份，空的就是原来传的那一份。见 FileStore */
    private String version;
    /** 压之前多大、什么类型，没换过就是空的 */
    private Long firstSize;
    private String firstMime;
    private LightEnum light;
    private String lightNote;
    private Date lightTime;
    private Boolean poster;
    /** false 是很多浏览器放不了，等压好 */
    private Boolean playable;
    private Integer seconds;

    public boolean isVideo() {
        return mime.startsWith("video/");
    }
}
