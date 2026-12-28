package com.yugao.dto.board;

import java.util.Date;
import com.yugao.enums.StatusEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class UpdateBoardDTO {

    @NotNull(message = "Board ID cannot be null")
    private Long id;

    @NotBlank(message = "Board name cannot be blank")
    private String name;

    @NotBlank(message = "Board description cannot be blank")
    private String description;

    @NotNull(message = "Board status cannot be null")
    private StatusEnum status;

    @NotBlank(message = "Icon URL cannot be blank")
    private String iconUrl;

    private Boolean anonymous; // 不显示是谁写的。有帖子以后不能再改

    private Date closeTime; // 到这时候自动封存，空就是一直开着

    private Long categoryId; // 属于哪个大分类，0 表示没分
}
