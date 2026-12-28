package com.yugao.dto.post;

import java.util.Date;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;


@Data
public class NewDiscussPostDTO {

    @NotNull(message = "Board ID cannot be empty")
    private Long boardId;

    // 太长了 重新考虑最大值
    @NotBlank(message = "Title cannot be empty")
    @Size(min = 1, max = 50, message = "Title length must be between 1 and 50")
    private String title;

    @NotBlank(message = "Content cannot be empty")
    @Size(min = 1, max = 5000, message = "Content length must be between 1 and 5000")
    private String content;

    @Valid
    private NewPlayDTO play; // 普通帖子为空

    /** 填了就是时间胶囊：到这时候才公开 */
    private Date openTime;

    @Valid
    private NewPollDTO poll; // 不带投票时为空

}
