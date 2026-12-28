package com.yugao.dto.system;

import com.yugao.enums.CompressQualityEnum;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CompressionDTO(
        @NotNull Boolean enabled,
        @NotNull CompressQualityEnum quality,
        @NotNull @Min(640) @Max(7680) Integer maxSide
) {
}
