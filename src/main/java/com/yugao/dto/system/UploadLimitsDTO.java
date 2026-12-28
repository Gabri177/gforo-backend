package com.yugao.dto.system;

import com.yugao.domain.file.UploadSize;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 只带改过的称号就行。version 是打开页面时拿到的，别人先改过就对不上。
 * 每一样最大能填多少，要看 application.yml，在服务里检查。
 */
public record UploadLimitsDTO(
        @NotNull @Size(max = 64) String version,
        @NotNull UploadSize start,
        @NotNull @Size(max = 1000) List<@NotNull Change> titles
) {
    /** 空的就是不加：等级会跟着低一级 */
    public record Change(@NotNull Long id, Integer imageMb, Integer fileMb, Integer spaceMb) {

        public UploadSize size() {
            return new UploadSize(imageMb, fileMb, spaceMb);
        }
    }
}
