package com.yugao.vo.file;

import lombok.Data;

import java.util.Date;

@Data
public class UploadFileVO {
    /** 用来拼网址，见 FileController.read */
    private String fileKey;
    private String name;
    private Long size;
    private Boolean image;
    private Integer width;
    private Integer height;
    private Integer downloads;
    /** 压之前多大，没换过就是空的 */
    private Long firstSize;
    /** 还在压 */
    private Boolean pending;
    /** 视频的封面做好了 */
    private Boolean poster;
    private Date createTime;
}
