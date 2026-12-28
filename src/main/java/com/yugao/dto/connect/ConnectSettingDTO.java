package com.yugao.dto.connect;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ConnectSettingDTO(@NotNull @Min(1) @Max(365) Integer idleDays, @NotNull @Min(1) @Max(730) Integer ageDays) {
}
