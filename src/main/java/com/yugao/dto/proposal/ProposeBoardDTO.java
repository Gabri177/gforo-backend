package com.yugao.dto.proposal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ProposeBoardDTO {

    @NotBlank
    @Size(max = 20)
    private String name;

    /** 这个板块聊什么，建好后就是板块简介 */
    @NotBlank
    @Size(max = 200)
    private String description;
}
