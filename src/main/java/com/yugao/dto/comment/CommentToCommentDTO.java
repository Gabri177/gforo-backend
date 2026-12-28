package com.yugao.dto.comment;

import com.yugao.enums.CommentEntityTypeEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CommentToCommentDTO {

    @NotNull(message = "EntityType cannot be null")
    private CommentEntityTypeEnum entityType; // 评论类型

    @NotNull(message = "EntityId cannot be null")
    private Long entityId; // 评论的帖子Id 或者 评论的评论的Id

    @NotBlank(message = "Content cannot be empty")
    @Size(min = 1, max = 500, message = "Content length must be between 1 and 500")
    private String content; // 评论内容

    @NotNull(message = "PostId cannot be null")
    private Long postId;

    /** 在回楼里的哪一条。是谁写的由后端去查，匿名板块里前端不知道对方是谁 */
    private Long replyToId;

    /** 段评：在说原文里的哪一句 */
    @Size(max = 200, message = "Quote is too long")
    private String quote;

    /** 不用填，该通知谁由后端来定。留着是为了旧的页面还能用 */
    private Long toCommentUserId;
}
