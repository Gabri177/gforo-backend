package com.yugao.dto.brick;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class GrantBricksDTO {

    /** 不填就是发给所有人 */
    private Long userId;

    /** 负数是扣，只能对一个人扣 */
    @NotNull
    @Min(-10000)
    @Max(10000)
    private Integer amount;

    @NotBlank
    @Size(max = 60)
    private String note;

    /** 每次打开表单生成一个，网络不好重复提交时不会发两遍 */
    @NotBlank
    @Pattern(regexp = "[0-9a-fA-F-]{36}")
    private String requestId;
}
