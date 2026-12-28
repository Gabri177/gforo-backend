package com.yugao.service.data.chat.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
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
    public List<PrivateMessage> getMessagesBySession(Long sessionId, Long after, Long before, int limit) {
        boolean onwards = after != null;
        // 编号就是先后。时间只精确到秒，同一秒发的几条分不出来
        List<PrivateMessage> page = lambdaQuery()
                .eq(PrivateMessage::getSessionId, sessionId)
                .gt(onwards, PrivateMessage::getId, after)
                .lt(before != null, PrivateMessage::getId, before)
                .orderBy(true, onwards, PrivateMessage::getId)
                .last("LIMIT " + Math.max(1, Math.min(limit, MOST)))
                .list();
        return onwards ? page : page.reversed();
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


}
