package com.yugao.dto.system;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** address 空着就是不固定，按大家打开的网址算。codeMinutes 长了，没收到激活邮件的人要等更久才能重新注册，所以最多 30 分钟。 */
public record SiteSettingDTO(@NotNull @Size(max = 200) String address,
                             @NotNull @Min(1) @Max(30) Integer codeMinutes, @NotNull @Min(1) @Max(30) Integer mailMinutes,
                             @NotNull @Min(3) @Max(100) Integer loginTries,
                             @NotNull @Min(0) @Max(365) Integer usernameDays, @NotNull @Min(0) @Max(365) Integer emailDays) {
}
