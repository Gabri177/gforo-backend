package com.yugao.service.data.chat.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.mapper.chat.PrivateMessageMapper;
import com.yugao.service.data.chat.PrivateMessageService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Date;
import java.util.List;

@Service
public class PrivateMessageServiceImpl extends ServiceImpl<PrivateMessageMapper, PrivateMessage>
        implements PrivateMessageService {

    @Override
    public List<PrivateMessage> getMessagesBySession(Long sessionId) {
        return lambdaQuery()
                .eq(PrivateMessage::getSessionId, sessionId)
                .orderByAsc(PrivateMessage::getCreateTime)
                // 时间只精确到秒，同一秒发的几条要靠编号排先后
                .orderByAsc(PrivateMessage::getId)
                .list();
    }

    @Override
    public PrivateMessage getLastMessage(Long sessionId) {
        return lambdaQuery()
                .eq(PrivateMessage::getSessionId, sessionId)
                .orderByDesc(PrivateMessage::getCreateTime)
                .orderByDesc(PrivateMessage::getId)
                .last("LIMIT 1")
                .one();
    }

    @Override
    public List<PrivateMessage> searchMessagesBySessionIds(List<Long> sessionIds, String keyword, Integer limit) {
        if (sessionIds == null || sessionIds.isEmpty() || !StringUtils.hasText(keyword)) {
            return List.of();
        }

        int safeLimit = Math.max(1, Math.min(limit == null ? 8 : limit, 20));
        int queryLimit = Math.min(safeLimit * 8, 160);

        return lambdaQuery()
                .in(PrivateMessage::getSessionId, sessionIds)
                .like(PrivateMessage::getContent, keyword.trim())
                .orderByDesc(PrivateMessage::getCreateTime)
                .last("LIMIT " + queryLimit)
                .list();
    }

    @Override
    public void sendMessage(PrivateMessage message) {
        message.setCreateTime(new Date());
        message.setIsRead(false);
        save(message);
    }

    @Override
    public boolean hasUnreadMessage(Long sessionId, Long userId) {
        return lambdaQuery()
                .eq(PrivateMessage::getSessionId, sessionId)
                .eq(PrivateMessage::getReceiverId, userId)
                .eq(PrivateMessage::getIsRead, false)
                .exists();
    }

}
