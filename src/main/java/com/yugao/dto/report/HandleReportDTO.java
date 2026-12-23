package com.yugao.dto.report;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class HandleReportDTO {

    @NotNull
    private Long id;

    @NotNull
    private Boolean isApproved; // 是否通过举报处理

    @Size(max = 300)
    private String handleNote; // 处理备注
}
