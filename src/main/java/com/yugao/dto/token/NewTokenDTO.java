package com.yugao.dto.token;

import com.yugao.enums.TokenScopeEnum;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

@Data
public class NewTokenDTO {

    @NotBlank(message = "Name cannot be empty")
    @Size(max = 30, message = "Name is too long")
    private String name;

    /** 几天后过期，空的是不过期 */
    @Min(value = 1, message = "Too short")
    @Max(value = 366, message = "Too long")
    private Integer days;

    @NotEmpty(message = "Choose at least one")
    private Set<TokenScopeEnum> scopes;
}
