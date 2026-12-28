package com.yugao.dto.chat;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

@Data
public class PrivateMessageDTO {

    private Long sessionId;

    private Long senderId;

    private Long receiverId;

    private String content;

    /** 发送人自己编的号，原样放在回执里。不存，也不给对方看。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String ref;

    /** 是哪个令牌代发的，只由后端填 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String via;
}
