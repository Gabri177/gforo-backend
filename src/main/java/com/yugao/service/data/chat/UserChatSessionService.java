package com.yugao.service.data.chat;


import com.baomidou.mybatisplus.spring.service.IService;
import com.yugao.domain.chat.UserChatSession;

import java.util.List;

public interface UserChatSessionService extends IService<UserChatSession> {

    void createUserChatSessionPair(Long sessionId, Long userAId, Long userBId);
}
