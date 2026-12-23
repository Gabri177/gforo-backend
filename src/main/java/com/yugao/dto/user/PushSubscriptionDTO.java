package com.yugao.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PushSubscriptionDTO {

    @NotBlank @Size(max = 1000)
    private String endpoint;
    @NotBlank @Size(max = 100)
    private String p256dh;
    @NotBlank @Size(max = 40)
    private String auth;
    private String lang;
}
