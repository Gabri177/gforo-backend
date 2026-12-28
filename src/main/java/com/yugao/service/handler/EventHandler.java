package com.yugao.service.handler;

import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.constants.EventTypes;
import com.yugao.constants.EventTopics;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.email.HtmlEmail;
import com.yugao.domain.event.Event;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.report.Report;
import com.yugao.domain.title.Title;
import com.yugao.domain.user.User;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.event.EventProducer;
import com.yugao.service.data.title.TitleService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class EventHandler {

    private final EventProducer eventProducer;
    private final TitleService titleService;
    private final CommunityMapper communityMapper;
    private final NotificationService notificationService;
    private final Anonymity anonymity;

    /** 被对方拉黑了，就不打扰。匿名板块里照样通知：少了一条，对方就知道是谁写的了。 */
    private boolean unwanted(Long to, Long from, EntityTypeEnum type, Long entityId) {
        return communityMapper.hasBlocked(to, from) && !anonymity.hides(type, entityId);
    }

    public void notifyComment(Long toUserId, Comment comment){

        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        // 如果评论者和被评论者是同一个人，则不发送通知
        if (currentUserId.equals(toUserId) || unwanted(toUserId, currentUserId, EntityTypeEnum.COMMENT, comment.getId()))
            return;
        // 创建通知对象
        Notification not = new Notification();
        not.setSenderId(currentUserId);
        if (comment.getEntityType() == CommentEntityTypeEnum.POST)
            not.setType(NotificationTypeEnum.COMMENT_POST);
        else
            not.setType(NotificationTypeEnum.COMMENT_COMMENT);
        not.setTargetId(toUserId);
        not.setEntityType(EntityTypeEnum.COMMENT);
        not.setEntityId(comment.getId());
        not.setStatus(StatusEnum.NORMAL);
        // 发送评论事件
        eventProducer.send(
                EventTopics.NOTIFICATION_COMMENT, toUserId.toString(),
                comment.getEntityType() == CommentEntityTypeEnum.POST ?
                Event.create(EventTypes.COMMENT_TO_POST, "Comment to Post", null, not) :
                Event.create(EventTypes.COMMENT_TO_COMMENT, "Comment to Comment", null, not)
        );
    }

    public void notifyLike(Long toUserId, Long entityId, Boolean isPost){
        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        if (currentUserId.equals(toUserId) || unwanted(toUserId, currentUserId, isPost ? EntityTypeEnum.POST : EntityTypeEnum.COMMENT, entityId))
            return;
        Notification not = new Notification();
        not.setSenderId(currentUserId);
        not.setType(NotificationTypeEnum.LIKE);
        not.setTargetId(toUserId);
        if (isPost)
            not.setEntityType(EntityTypeEnum.POST);
        else
            not.setEntityType(EntityTypeEnum.COMMENT);
        not.setEntityId(entityId);
        not.setStatus(StatusEnum.NORMAL);
        // 发送点赞事件
        eventProducer.send(
                EventTopics.NOTIFICATION_LIKE, toUserId.toString(),
                isPost ?
                Event.create(EventTypes.LIKE_POST, "Notification", "null", not) :
                Event.create(EventTypes.LIKE_COMMENT, "Notification", "null", not)
        );
    }

    public void sendHtmlEmail(String to, String subject, String content, String eventType) {
        eventProducer.send(
                EventTopics.SEND_VERIFICATION_EMAIL, to,
                Event.create(
                        eventType,
                        "Email",
                        "null",
                        HtmlEmail.builder()
                                .to(to)
                                .subject(subject)
                                .content(content)
                                .build()
                )
        );
    }

    public void notifySystem(Notification not) {
        eventProducer.send(
                EventTopics.NOTIFICATION_SYSTEM,
                Event.create(
                        EventTypes.SYSTEM_MESSAGE,
                        "System",
                        "null",
                        not
                )
        );
    }

    public void notifyDelete(Long toUserId, Class<?> clazz, Object obj){

        Long currentUserId = SecurityUtils.mustGetLoginUserId();

        if (currentUserId.equals(toUserId))
            return;
        Notification not = new Notification();
        not.setSenderId(currentUserId);
        not.setType(NotificationTypeEnum.ADMIN);
        not.setTargetId(toUserId);
        not.setEntityType(EntityTypeEnum.NULL);
        not.setStatus(StatusEnum.NORMAL);
        if (clazz == Comment.class){
            not.setTitle("Your comment has been deleted");
            Comment cmt = (Comment) obj;
            not.setContent("Your comment with content: '" + cmt.getContent()+ "' has been deleted by admin");
        } else if (clazz == DiscussPost.class){
            not.setTitle("Your post has been deleted");
            DiscussPost post = (DiscussPost) obj;
            not.setContent("Your post with title: '" + post.getTitle()+ "' has been deleted by admin");
        } else {
            return ;
        }
        // 发送删除事件
        eventProducer.send(
                EventTopics.NOTIFICATION_ADMIN, toUserId.toString(),
                Event.create(EventTypes.DELETE, "Notification", "null", not)
        );

    }

    public void notifyRefreshUserInfo(Long toUserId){
        // 只要知道是谁，别把密码这些也放进队里
        User user = new User();
        user.setId(toUserId);
        eventProducer.send(
                EventTopics.REFRESH_USER_INFO, toUserId.toString(),
                Event.create(EventTypes.REFRESH_USER_INFO, "Notification", "null", user)
        );
    }

    public void notifyHandleReport(Long toUserId, Report rep){

        Long currentUserId = SecurityUtils.mustGetLoginUserId();

        if (currentUserId.equals(toUserId))
            return;
        Notification not = new Notification();
        not.setSenderId(currentUserId);
        not.setType(NotificationTypeEnum.ADMIN);
        not.setTargetId(toUserId);
        not.setEntityType(EntityTypeEnum.NULL);
        not.setStatus(StatusEnum.NORMAL);
        not.setTitle("Your Report has been handled");
        not.setContent("Detail: " + rep.getHandleNote());
        // 发送删除事件
        eventProducer.send(
                EventTopics.NOTIFICATION_ADMIN, toUserId.toString(),
                Event.create(EventTypes.HANDLE_REPORT, "Notification", "null", not)
        );
    }

    /** 表情回应的通知。content 是哪一种表情 */
    public void notifyReaction(Long toUserId, EntityTypeEnum type, Long entityId, ReactionKindEnum kind) {
        Long me = SecurityUtils.mustGetLoginUserId();
        if (me.equals(toUserId) || unwanted(toUserId, me, type, entityId))
            return;
        Notification not = new Notification();
        not.setSenderId(me);
        not.setType(NotificationTypeEnum.REACTION);
        not.setTargetId(toUserId);
        not.setEntityType(type);
        not.setEntityId(entityId);
        not.setContent(kind.name());
        not.setStatus(StatusEnum.NORMAL);
        notificationService.addNotification(not);
    }

    public void notifyNewTitle(Long toUserId, Long titleId){

        Long currentUserId = SecurityUtils.getLoginUserId();
        if (currentUserId == null)
            currentUserId = toUserId;
        Title title = titleService.getTitleById(titleId);
        Notification not = new Notification();
        not.setSenderId(currentUserId);
        not.setType(NotificationTypeEnum.ADMIN);
        not.setTargetId(toUserId);
        not.setEntityType(EntityTypeEnum.TITLE);
        not.setStatus(StatusEnum.NORMAL);
        not.setEntityId(titleId);
        not.setTitle("New title has been granted");
        not.setContent("You have been granted a new title: " + title.getName());
        eventProducer.send(
                EventTopics.POP_UP_HINT, toUserId.toString(),
                Event.create(
                        EventTypes.NEW_TITLE,
                        "Notification",
                        "null",
                        not
                )
        );
    }

    /** 匿名板块里说话不加经验：等级是公开的，跟着涨就露馅了。删掉时也不扣。 */
    public void handleExpChange(Long userId ,EntityTypeEnum type, Long entityId, Integer exp){

        if (anonymity.hides(type, entityId))
            return;

        Map<String, Object> map = Map.of(
                "userId", userId,
                "entityType", type.getValue(),
                "entityId", entityId,
                "exp", exp
        );
        Event<Object> event = Event.builder()
                .metadata(map)
                .build();
        eventProducer.send(
                EventTopics.EXP_CHANGE, userId.toString(),
                event
        );
    }



    public void notifyDeleteSession(Long toUserId, Long sessionId) {
        Map<String, Object> map = Map.of(
                "toUserId", toUserId,
                "sessionId", sessionId
        );
        Event<Object> event = Event.builder()
                .eventType(EventTypes.DELETE_CHAT_SESSION)
                .metadata(map)
                .build();
        eventProducer.send(
                EventTopics.MESSAGE, toUserId.toString(),
                event
        );
    }

}
