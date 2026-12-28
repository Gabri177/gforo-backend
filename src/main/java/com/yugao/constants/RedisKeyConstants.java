package com.yugao.constants;

import com.yugao.enums.LikeTypeEnum;

import java.time.LocalDate;

public final class RedisKeyConstants {

    private RedisKeyConstants() {}

    public static final String SPLIT = ":";
    // 使用场景
    public static final String LOGIN = "login";
    public static final String REGISTER = "register";
    public static final String FORGET_PASSWORD = "forget_password";
    public static final String RESET_PASSWORD = "reset_password";
    public static final String ACTIVATE_ACCOUNT = "activate_account";
    public static final String CHANGE_EMAIL = "change_email";

    // 图片验证码相关
    private static final String GRAPH_CAPTCHA_VERIFIED = "graph_captcha_verified";
    private static final String GRAPH_CAPTCHA = "graph_captcha";

    // 数字验证码相关
    private static final String SIX_DIGIT_CAPTCHA = "six_digit_captcha";
    private static final String SIX_DIGIT_CAPTCHA_VERIFIED = "six_digit_captcha_verify";

    // 访问令牌相关
    private static final String USER_SESSION = "user_session";

    // 统计相关
    public static final String ONLINE_USER = "online_user";
    /** 每个人自己的，过几分钟没动静就没了。后面接用户编号 */
    public static final String ONLINE_NOW = "online_now:";
    public static final String SYSTEM_PV_TOTAL = "system_pv_total";
    private static final String SYSTEM_PV = "system_pv";
    private static final String SYSTEM_UV = "system_uv";
    public static final String DAILY_ACTIVE_USER = "daily_active_user";
    public static final String MONTHLY_ACTIVE_USER = "monthly_active_user";

    // 请求账号激活邮件

    // User信息的缓存
    public static final String USER_INFO = "user";

    // 点赞相关
    private static final String LIKE = "like";


    /** 有新帖或帖子被删时，在这个频道里广播 */
    public static final String POST_STREAM = "post:stream";
    public static final String NOTICE_STREAM = "notice:stream";
    /** 令牌失效了，开着的连接要马上断开 */
    public static final String TOKEN_STREAM = "token:stream";
    public static final String PIXEL_STREAM = "pixel:stream";

    // 最近几个小时的点赞数，给小镇的天气用
    public static final String LIKE_PULSE = "town:likes:";
    /** 私信的连接在别的后端上时，在这个频道里转告 */
    public static final String SOCKET_RELAY = "socket:relay";


    // 图形验证码
    public static String buildGraphCaptchaKey(String captchaId) {
        return GRAPH_CAPTCHA + SPLIT + captchaId;
    }


    // 图形验证码验证通过: captcha_verified: + scene + symbol
    public static String buildGraphCaptchaVerifiedKey(String scene, String symbol) {
        return GRAPH_CAPTCHA_VERIFIED + SPLIT + scene + SPLIT + symbol;
    }

    // 用户会话
    public static String buildUserSessionKey(Long userId) {
        return USER_SESSION + SPLIT + userId;
    }

    public static String buildSixDigitCaptchaKey(String scene, String symbol) {

        return SIX_DIGIT_CAPTCHA + SPLIT + scene + SPLIT + symbol;
    }

    public static String buildSixDigitCaptchaVerifiedKey(String scene, String symbol) {
        return SIX_DIGIT_CAPTCHA_VERIFIED + SPLIT + scene + SPLIT + symbol;
    }

    public static String buildRegisterEmailIntervalKey(String email) {

        return REGISTER + SPLIT + email;
    }

    // 用于存储用户对某个对象的点赞状态
    public static String buildLikeKeyWithUserId(Long userId, LikeTypeEnum likeType, Long targetId) {
        return LIKE + SPLIT + userId + SPLIT + likeType.getValue() + SPLIT + targetId;
    }

    // 用来计算针对某个对象总的点赞数
    public static String buildLikeKeyWithTargetId(Long targetId, LikeTypeEnum likeType) {
        return LIKE + SPLIT + likeType.getValue() + SPLIT + targetId;
    }

    public static String buildUserCacheKey(Long userId) {
        return USER_INFO + SPLIT + userId;
    }

    public static String buildSystemPvKey(LocalDate date) {
        return SYSTEM_PV + SPLIT + date.toString();
    }

    public static String buildSystemUvKey(LocalDate date) {
        return SYSTEM_UV + SPLIT + date.toString();
    }

}

