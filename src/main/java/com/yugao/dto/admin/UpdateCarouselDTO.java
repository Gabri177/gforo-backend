package com.yugao.dto.admin;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class UpdateCarouselDTO extends AddCarouselDTO {

    @NotNull(message = "Id cannot be null")
    private Long id;
}
