package com.yugao.service.data.notification;

import com.yugao.domain.notification.Notification;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;

import java.util.List;

public interface NotificationService {

    Long getNotificationCount(Long targetId);

    Long getReadNotificationCount(Long targetId);

    Long getUnreadNotificationCount(Long targetId);

    Notification getNotificationById(Long id);

    List<Notification> getAllNotifications(Long targetId);

    List<Notification> getAllNotifications(Long targetId, Integer currentPage, Integer pageSize, Boolean isAsc);

    List<Notification> getReadNotifications(Long targetId, Integer currentPage, Integer pageSize);

    List<Notification> getUnreadNotifications(Long targetId, Integer currentPage, Integer pageSize);

    void addNotification(Notification notification);

    void deleteNotification(Long notificationId);

    /** 撤掉某人关于某个东西的所有通知，不管是谁触发的 */
    void withdraw(Long receiverId, Long entityId, EntityTypeEnum entityType);

    void updateNotification(Notification notification);

    Notification get(Long senderId,
            Long receiverId,
            Long entityId,
            EntityTypeEnum entityType,
            NotificationTypeEnum type);
    void delete(Long senderId,
                Long receiverId,
                Long entityId,
                EntityTypeEnum entityType,
                NotificationTypeEnum type);

}
