package com.yugao.service.business.brick;

import com.yugao.domain.notification.Notification;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.notification.NotificationMapper;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Map;

/**
 * 和砖有关的通知。标题存代号，内容存 JSON，由前端按界面语言显示。
 * 不走 NotificationService.addNotification：那里同一个人对同一个帖子只留一条，点过赞再送砖就收不到了。
 */
@Component
@RequiredArgsConstructor
public class BrickNotifier {

    private final NotificationMapper notificationMapper;

    /** @param targetId 0 表示发给所有人 */
    public void send(Long senderId, Long targetId, String title, Map<String, Object> content, EntityTypeEnum entityType, Long entityId) {
        Notification notification = new Notification();
        notification.setSenderId(senderId);
        notification.setTargetId(targetId);
        notification.setType(NotificationTypeEnum.BRICK);
        notification.setTitle(title);
        notification.setContent(SerializeUtil.toJson(content));
        notification.setEntityType(entityType);
        notification.setEntityId(entityId);
        notification.setStatus(StatusEnum.NORMAL);
        notification.setCreateTime(new Date());
        notificationMapper.insert(notification);
    }
}
