package com.yugao.dto.title;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateTitleDTO {

    @NotNull(message = "ID cannot be null")
    private Long id;

    @NotBlank(message = "Name cannot be blank")
    @Size(max = 20, message = "Name is too long")
    private String name;

    @Size(max = 100, message = "Description is too long")
    private String description;

    /** 等级称号要多少经验，不填就是不改 */
    @Min(value = 0, message = "Experience is out of range")
    @Max(value = 1_000_000, message = "Experience is out of range")
    private Integer conditionValue;

    /** 站内的图，或者一个网址。不填就是不改 */
    @Size(max = 200, message = "Image address is too long")
    @Pattern(regexp = "|/[^/\\s]\\S*|https?://\\S+", message = "Image address is invalid")
    private String iconUrl;

    /** 动效的名字，空字符串就是由前端按图案配。不填就是不改 */
    @Pattern(regexp = "[a-z]{0,20}", message = "Effect is invalid")
    private String effect;

    /** 有了它，单个文件最大能传多少 MB，0 就是不加。不填就是不改 */
    @Min(value = 0, message = "File size is out of range")
    @Max(value = 10_240, message = "File size is out of range")
    private Integer fileMb;
}
