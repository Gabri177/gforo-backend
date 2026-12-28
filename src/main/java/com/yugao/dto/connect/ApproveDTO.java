package com.yugao.dto.connect;

import com.yugao.enums.TokenScopeEnum;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

/** connection 是接着用原来的哪一条，空的是新的一条。 */
public record ApproveDTO(@NotNull @Size(max = 60) String ask, @NotEmpty Set<@NotNull TokenScopeEnum> scopes, Long connection) {
}
