package com.yugao.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.EventTopics;
import com.yugao.constants.EventTypes;
import com.yugao.converter.TitleConverter;
import com.yugao.domain.event.Event;
import com.yugao.domain.email.HtmlEmail;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.title.Title;
import com.yugao.domain.user.User;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.netty.util.WsUtil;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.service.data.title.TitleService;
import com.yugao.util.mail.MailClientUtil;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

/** 通知、经验、邮件这些不用让人等的事。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventConsumer implements EventSubscriber {

    private final MailClientUtil mailClient;
    private final ObjectMapper objectMapper;
    private final WsUtil wsUtil;
    private final NotificationService notificationService;
    private final TitleService titleService;
    private final TitleBusinessService titleBusinessService;
    private final Once once;

    @Override
    public Map<String, Handler> topics() {
        return Map.of(
                EventTopics.NOTIFICATION_LIKE, event -> {
                    if (Objects.equals(event.getEventType(), EventTypes.LIKE_COMMENT))
                        notice(event, WsMessageTypeEnum.LIKE_COMMENT, "你有新的评论被点赞了");
                    else
                        notice(event, WsMessageTypeEnum.LIKE_POST, "你有新的帖子被点赞了");
                },
                EventTopics.NOTIFICATION_COMMENT, event -> {
                    if (Objects.equals(event.getEventType(), EventTypes.COMMENT_TO_POST))
                        notice(event, WsMessageTypeEnum.COMMENT_POST, "你的帖子被回复了");
                    else
                        notice(event, WsMessageTypeEnum.COMMENT_COMMENT, "你的评论被回复了");
                },
                EventTopics.NOTIFICATION_ADMIN, event -> {
                    if (Objects.equals(event.getEventType(), EventTypes.HANDLE_REPORT))
                        notice(event, WsMessageTypeEnum.HANDLE_REPORT, "你的举报被处理了");
                    else
                        notice(event, WsMessageTypeEnum.DELETE_ENTITY, "你的内容被删除了");
                },
                EventTopics.POP_UP_HINT, this::newTitle,
                EventTopics.EXP_CHANGE, this::expChange,
                EventTopics.NOTIFICATION_SYSTEM, event -> {
                    Notification not = event.getPayloadAs(Notification.class, objectMapper);
                    if (not != null)
                        wsUtil.sendMsgToAll(WsMessageTypeEnum.SYSTEM, SerializeUtil.toJson(not));
                },
                EventTopics.MESSAGE, event -> {
                    Long toUserId = event.getMetadataValue("toUserId", Long.class, objectMapper);
                    Long sessionId = event.getMetadataValue("sessionId", Long.class, objectMapper);
                    wsUtil.sendMsg(toUserId.toString(), WsMessageTypeEnum.DELETE_SESSION, sessionId);
                },
                EventTopics.REFRESH_USER_INFO, event -> {
                    User user = event.getPayloadAs(User.class, objectMapper);
                    if (user != null)
                        wsUtil.sendMsg(user.getId().toString(), WsMessageTypeEnum.REFRESH_USER_INFO, "你的信息被修改了");
                },
                EventTopics.SEND_VERIFICATION_EMAIL, this::mail
        );
    }

    /** 先存好通知，再告诉正连着的人。 */
    private void notice(Event<?> event, WsMessageTypeEnum type, Object content) {
        Notification not = event.getPayloadAs(Notification.class, objectMapper);
        if (not != null && once.run(event.getEventId(), () -> notificationService.addNotification(not)))
            wsUtil.sendMsg(not.getTargetId().toString(), type, content);
    }

    private void newTitle(Event<?> event) {
        Notification not = event.getPayloadAs(Notification.class, objectMapper);
        Title title = not == null ? null : titleService.getTitleById(not.getEntityId());
        if (title != null)
            notice(event, WsMessageTypeEnum.NEW_TITLE, SerializeUtil.toJson(TitleConverter.toSimpleTitleVO(title)));
    }

    private void expChange(Event<?> event) {
        EntityTypeEnum type = EntityTypeEnum.fromValue(event.getMetadataValue("entityType", Integer.class, objectMapper));
        Long entityId = event.getMetadataValue("entityId", Long.class, objectMapper);
        Integer exp = event.getMetadataValue("exp", Integer.class, objectMapper);
        Long userId = event.getMetadataValue("userId", Long.class, objectMapper);
        if (entityId == null || exp == null || exp == 0 || userId == null || (type != EntityTypeEnum.POST && type != EntityTypeEnum.COMMENT))
            return;
        String what = type == EntityTypeEnum.POST ? "帖子" : "评论";
        once.run(event.getEventId(), () -> {
            if (exp > 0)
                titleBusinessService.addExp(userId, exp, "发布" + what, type, entityId);
            else
                titleBusinessService.subtractExp(userId, -exp, "删除" + what, type, entityId);
        });
    }

    private void mail(Event<?> event) throws Exception {
        HtmlEmail email = event.getPayloadAs(HtmlEmail.class, objectMapper);
        try {
            mailClient.sendOrThrow(email.getTo(), email.getSubject(), email.getContent(), true);
        } catch (BusinessException e) {
            // 没设置邮箱，再试也没用
            if (e.getResultCode() != ResultCodeEnum.MAIL_NOT_CONFIGURED) throw e;
            log.warn("还没设置发信的邮箱，这封没有发");
        }
    }
}
