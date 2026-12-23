package com.yugao.dto.post;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class VoteDTO {

    @NotNull @Size(min = 1, max = 10)
    private List<Long> optionIds;
}
