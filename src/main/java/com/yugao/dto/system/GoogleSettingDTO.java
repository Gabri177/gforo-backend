package com.yugao.dto.system;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** clientSecret 留空表示沿用已保存的。redirectUri 是网站接谷歌回来的那个网址，检查时要用。 */
public record GoogleSettingDTO(
        @NotNull Boolean enabled,
        @NotNull @Size(max = 200) String clientId,
        @Size(max = 200) String clientSecret,
        @NotNull @Pattern(regexp = GoogleSettingDTO.REDIRECT) @Size(max = 300) String redirectUri
) {
    public static final String REDIRECT = "^https?://[^\\s/?#@]+/auth/google/callback$";

    @Override
    public String toString() {
        return "GoogleSettingDTO[" + clientId + ", enabled=" + enabled + "]";
    }
}
