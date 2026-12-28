package com.yugao.dto.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.enums.PlayKindEnum;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class NewPlayDTO {

    @NotNull(message = "Play cannot be empty")
    private PlayKindEnum kind;

    /** 各种玩法自己的设置，由它自己检查 */
    private JsonNode setting;
}
