package com.yugao.dto.system;

import com.yugao.enums.MailEncryptionEnum;
import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.ToString;

@Data
public class UpdateMailSettingDTO {

    @NotBlank(message = "cannot be empty")
    @Size(max = 200, message = "is too long")
    @Pattern(regexp = "^[A-Za-z0-9.\\-]+$", message = "must be a host name such as smtp.gmail.com")
    private String host;

    @NotNull(message = "cannot be empty")
    @Min(value = 1, message = "must be between 1 and 65535")
    @Max(value = 65535, message = "must be between 1 and 65535")
    private Integer port;

    @NotNull(message = "cannot be empty")
    private MailEncryptionEnum encryption;

    @NotBlank(message = "cannot be empty")
    @Email(message = "must be an email address")
    private String username;

    // 留空表示沿用已保存的密码
    @ToString.Exclude
    @Size(max = 200, message = "is too long")
    private String password;

    @Size(max = 60, message = "is too long")
    @Pattern(regexp = "^[^\\r\\n]*$", message = "cannot contain line breaks")
    private String fromName;
}
