package com.yugao.dto.file;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class StartUploadDTO {

    @Size(max = 500, message = "File name is too long")
    private String name;

    @NotNull(message = "Size cannot be null")
    @Min(value = 1, message = "File is empty")
    private Long size;
}
