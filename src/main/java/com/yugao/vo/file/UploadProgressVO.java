package com.yugao.vo.file;

/** 分块上传到哪儿了。传完时 file 才有值 */
public record UploadProgressVO(String fileKey, long received, UploadFileVO file) {
}
