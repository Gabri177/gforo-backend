package com.yugao.dto.proposal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ProposalGoalDTO {

    @NotNull
    @Min(50)
    @Max(100000)
    private Integer goal;
}
