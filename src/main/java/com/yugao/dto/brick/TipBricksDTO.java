package com.yugao.dto.brick;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class TipBricksDTO {

    @NotNull
    private Long postId;

    /** 不填就是送给主楼 */
    private Long commentId;

    @NotNull
    @Min(1)
    @Max(100)
    private Integer amount;

    @NotBlank
    @Pattern(regexp = "[0-9a-fA-F-]{36}")
    private String requestId;
}
