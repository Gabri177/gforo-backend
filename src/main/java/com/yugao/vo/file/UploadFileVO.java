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
    private Date createTime;
}
