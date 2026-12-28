package com.yugao.domain.file;

import com.yugao.enums.CompressQualityEnum;

/** 上传以后要不要压缩、怎么压。maxSide 是压完最长的那条边，像素 */
public record Compression(boolean enabled, CompressQualityEnum quality, int maxSide) {
}
