package com.yugao.dto.board;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class SaveCategoriesDTO {

    @NotNull @Size(max = 50) @Valid
    private List<Item> items;

    @Data
    public static class Item {
        private Long id; // 空表示新加的
        @NotBlank @Size(max = 20)
        private String name;
    }
}
