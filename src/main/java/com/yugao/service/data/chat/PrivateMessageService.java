package com.yugao.service.data.chat;

import com.baomidou.mybatisplus.spring.service.IService;
import com.yugao.domain.chat.PrivateMessage;

import java.util.List;

public interface PrivateMessageService extends IService<PrivateMessage> {

    int MOST = 200;

    /** 最多 {@link #MOST} 条，早的在前。聊上几万条的也不会一次全读进内存。 */
    List<PrivateMessage> getMessagesBySession(Long sessionId, Long after, Long before, int limit);


    List<PrivateMessage> searchMessagesBySessionIds(List<Long> sessionIds, String keyword, Integer limit);

    void sendMessage(PrivateMessage message);


}
