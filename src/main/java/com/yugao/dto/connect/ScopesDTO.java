package com.yugao.dto.connect;

import com.yugao.enums.TokenScopeEnum;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

public record ScopesDTO(@NotEmpty Set<@NotNull TokenScopeEnum> scopes) {
}
