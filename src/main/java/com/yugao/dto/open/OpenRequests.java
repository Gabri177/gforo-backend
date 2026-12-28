package com.yugao.dto.open;

import com.yugao.enums.ReactionKindEnum;
import com.yugao.service.business.chat.PrivateMessages;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 开放接口收的内容。长度上限和网站上的一样。 */
public interface OpenRequests {

    record NewPost(@NotNull(message = "boardId is required") Long boardId,
                   @NotBlank(message = "title is required") @Size(max = 50, message = "title can have at most 50 characters") String title,
                   @NotBlank(message = "content is required") @Size(max = 5000, message = "content can have at most 5000 characters") String content) {
    }

    /** to 是在回这个帖子里的哪一条，不填就是回帖子。quote 是在说原文里的哪一句，要和原文一样。 */
    record NewReply(@NotBlank(message = "content is required") @Size(max = 2000, message = "content can have at most 2000 characters") String content,
                    Long to, @Size(max = 200, message = "quote can have at most 200 characters") String quote) {
    }

    record NewMessage(@NotBlank(message = "content is required") @Size(max = PrivateMessages.MAX_LENGTH, message = "content can have at most 500 characters") String content) {
    }

    record NewReaction(@NotNull(message = "kind is required") ReactionKindEnum kind) {
    }

    /** onlyAuthor：只在楼主更新时提醒 */
    record FollowPost(boolean onlyAuthor) {
    }

    /** next 是收件箱给的位置，或者某一件的 id */
    record Seen(@NotBlank(message = "next is required") @Size(max = 100, message = "next is too long") String next) {
    }

    record NewUpload(@NotBlank(message = "name is required") @Size(max = 500, message = "name is too long") String name,
                     @NotNull(message = "size is required") @Min(value = 1, message = "size must be at least 1") Long size) {
    }
}
