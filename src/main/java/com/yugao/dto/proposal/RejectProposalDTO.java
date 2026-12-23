package com.yugao.dto.proposal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RejectProposalDTO {

    /** 会告诉提议的人和添过砖的人 */
    @NotBlank
    @Size(max = 200)
    private String note;
}
