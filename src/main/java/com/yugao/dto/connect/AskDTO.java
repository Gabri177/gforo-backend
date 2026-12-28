package com.yugao.dto.connect;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AskDTO(@NotNull @Size(max = 60) String ask) {
}
