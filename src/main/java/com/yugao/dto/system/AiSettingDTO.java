package com.yugao.dto.system;

import jakarta.validation.constraints.*;

/** key 留空表示沿用已保存的。 */
public record AiSettingDTO(
        @NotNull Boolean enabled,
        @Size(max = 300) @Pattern(regexp = "^[\\x21-\\x7e]*$") String key,
        @NotNull @Size(max = 60) String model,
        @NotNull @Min(1) @Max(10000) Integer dayMax
) {
    @Override
    public String toString() {
        return "AiSettingDTO[" + model + ", enabled=" + enabled + ", dayMax=" + dayMax + "]";
    }
}
