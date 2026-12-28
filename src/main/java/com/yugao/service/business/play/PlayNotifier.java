package com.yugao.service.business.play;

import com.yugao.domain.notification.Notification;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.notification.NotificationMapper;
import com.yugao.service.handler.NoticeStream;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Map;

/**
 * 玩法有了进展时的通知：悬赏有了结果、预言到期这些。标题存代号，内容存 JSON，由前端按界面语言显示。
 * 不走 NotificationService.addNotification：那里同一个人对同一个帖子只留一条。
 */
@Component
@RequiredArgsConstructor
public class PlayNotifier {

    private final NotificationMapper mapper;
    private final NoticeStream stream;

    /** @param commentId 说的是哪条回复，没有就是整个帖子 */
    public void send(Long senderId, Long targetId, String title, Map<String, Object> content, Long postId, Long commentId) {
        Notification not = new Notification();
        not.setSenderId(senderId);
        not.setTargetId(targetId);
        not.setType(NotificationTypeEnum.PLAY);
        not.setTitle(title);
        not.setContent(SerializeUtil.toJson(content));
        not.setEntityType(commentId == null ? EntityTypeEnum.POST : EntityTypeEnum.COMMENT);
        not.setEntityId(commentId == null ? postId : commentId);
        not.setStatus(StatusEnum.NORMAL);
        not.setCreateTime(new Date());
        mapper.insert(not);
        stream.changed(targetId);
    }
}
