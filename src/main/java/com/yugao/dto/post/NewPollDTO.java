package com.yugao.dto.post;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class NewPollDTO {

    @NotNull @Size(min = 2, max = 10)
    private List<@NotBlank @Size(max = 40) String> options;

    private boolean multiple; // 可以多选

    @Min(0) @Max(90)
    private int days; // 几天后结束，0 表示一直能投
}
