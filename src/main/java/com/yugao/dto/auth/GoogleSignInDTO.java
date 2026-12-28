package com.yugao.dto.auth;

import com.yugao.dto.system.GoogleSettingDTO;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 用谷歌登录的三步。symbol 是设备号，三步要在同一台设备上。 */
public final class GoogleSignInDTO {

    private GoogleSignInDTO() {}

    public record Start(
            @NotBlank @Size(max = 64) String symbol,
            @NotNull @Pattern(regexp = GoogleSettingDTO.REDIRECT) @Size(max = 300) String redirectUri,
            @Pattern(regexp = "[A-Za-z-]{2,10}") String lang) {}

    public record Finish(
            @NotBlank @Size(max = 64) String symbol,
            @NotBlank @Size(max = 100) String state,
            @NotBlank @Size(max = 2000) String code) {}

    /** 第一次来的人，给自己起个名字、选个头像。 */
    public record Join(
            @NotBlank @Size(max = 64) String symbol,
            @NotBlank @Size(max = 100) String ticket,
            @NotBlank @Size(max = 10) String nickname,
            @NotNull @Pattern(regexp = "/avatars/\\d{1,3}\\.svg") String headerUrl) {}
}
