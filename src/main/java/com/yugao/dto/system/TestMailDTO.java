package com.yugao.dto.system;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class TestMailDTO {

    @NotBlank(message = "cannot be empty")
    @Email(message = "must be an email address")
    private String to;
}
