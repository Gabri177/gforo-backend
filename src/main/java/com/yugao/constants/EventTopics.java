package com.yugao.constants;

/** 放到后台慢慢办的事，按话题分开排队，见 {@link com.yugao.event.EventProducer}。 */
public final class EventTopics {

    private EventTopics() {}

    public static final String NOTIFICATION_COMMENT = "notification-comment";
    public static final String NOTIFICATION_LIKE = "notification-like";
    public static final String MESSAGE = "message";
    public static final String NOTIFICATION_SYSTEM = "notification-system";
    public static final String SEND_VERIFICATION_EMAIL = "send-verification-email";
    public static final String NOTIFICATION_ADMIN = "notification-admin";
    public static final String REFRESH_USER_INFO = "refresh-user-info";
    public static final String POP_UP_HINT = "pop-up-hint";
    public static final String EXP_CHANGE = "exp-change";
    /** 压图片和视频的服务办完一件，报告结果。那一头是 media/queue.go */
    public static final String MEDIA_DONE = "media-done";
}
