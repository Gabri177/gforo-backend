package com.yugao.dto.admin;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class CarouselOrderDTO {

    @NotEmpty
    @Size(max = 500)
    private List<@NotNull Long> ids;
}
