package com.yugao.dto.moderation;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class MuteDTO {

    /** 从现在起多少小时，最多一年 */
    @NotNull
    @Min(1)
    @Max(24 * 365)
    private Integer hours;

    /** 对方看得到 */
    @Size(max = 200)
    private String reason;
}
