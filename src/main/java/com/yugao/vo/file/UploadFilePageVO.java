package com.yugao.vo.file;

import java.util.List;

/** @param used 已经用了多少字节，quota 是一共能用多少，saved 是自动压缩一共省了多少 */
public record UploadFilePageVO(long totalRows, List<UploadFileVO> files, long used, long quota, long saved) {
}
