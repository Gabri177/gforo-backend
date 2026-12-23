package com.yugao.dto.proposal;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class BackProposalDTO {

    /** 超过还缺的或每人上限时，只收能收的部分 */
    @NotNull
    @Min(1)
    private Integer amount;

    @NotBlank
    @Pattern(regexp = "[0-9a-fA-F-]{36}")
    private String requestId;
}
