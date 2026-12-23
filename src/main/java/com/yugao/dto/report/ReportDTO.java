package com.yugao.dto.report;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import com.yugao.enums.EntityTypeEnum;
import lombok.Data;

@Data
public class    ReportDTO {

    @NotNull
    private EntityTypeEnum targetType; // 举报对象类型（post/2comment）
    @NotNull
    private Long targetId; // 被举报对象的ID
    @NotBlank
    @Size(max = 300)
    private String reason; // 举报详细说明
}
