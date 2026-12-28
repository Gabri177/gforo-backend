package com.yugao.service.business.moderation;

import com.yugao.domain.notification.Notification;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.util.security.SecurityUtils;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Map;

/** 恢复、禁言、锁帖以后告诉对方。标题存代号，内容存 JSON，由前端按界面语言显示。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModerationNotifier {

    private final NotificationService notificationService;

    /** 事情已经做完了，通知没发出去也不算失败 */
    public void send(Long toUserId, String title, Map<String, Object> content) {
        Long me = SecurityUtils.mustGetLoginUserId();
        if (me.equals(toUserId))
            return;
        try {
            Notification notification = new Notification();
            notification.setSenderId(me);
            notification.setTargetId(toUserId);
            notification.setType(NotificationTypeEnum.ADMIN);
            notification.setTitle(title);
            notification.setContent(SerializeUtil.toJson(content));
            notification.setEntityType(EntityTypeEnum.NULL);
            notification.setStatus(StatusEnum.NORMAL);
            notification.setCreateTime(new Date());
            notificationService.addNotification(notification);
        } catch (RuntimeException e) {
            log.error("Failed to tell user {} about {}", toUserId, title, e);
        }
    }
}
