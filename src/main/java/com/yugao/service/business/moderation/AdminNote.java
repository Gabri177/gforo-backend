package com.yugao.service.business.moderation;

import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import lombok.Getter;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一次管理操作动了谁、改了什么。服务在做事的时候顺手写在这里，做成功以后由 AdminLogAspect 存起来。
 * 不是管理操作时写了也没有用，所以服务不用管是谁在调用。密码和密钥一类的不要写进来。
 */
@Getter
public final class AdminNote {

    public static final String POST = "POST", COMMENT = "COMMENT", USER = "USER", MESSAGE = "MESSAGE", BOARD = "BOARD";
    private static final int NAME_MAX = 200, VALUE_MAX = 300;
    private static final ThreadLocal<AdminNote> CURRENT = new ThreadLocal<>();

    private String targetType;
    private Long targetId;
    private String targetName;
    private final Map<String, Object> detail = new LinkedHashMap<>();
    private boolean skipped;

    private AdminNote() {}

    public static AdminNote open() {
        AdminNote note = new AdminNote();
        CURRENT.set(note);
        return note;
    }

    public static void close() {
        CURRENT.remove();
    }

    public static void about(String type, Long id, String name) {
        AdminNote note = CURRENT.get();
        if (note == null)
            return;
        note.targetType = type;
        note.targetId = id;
        note.targetName = cut(name, NAME_MAX);
    }

    /** 没有单独的页面可以去的，比如身份、称号、公告 */
    public static void about(String name) {
        about(null, null, name);
    }

    public static void about(DiscussPost post) {
        if (post != null)
            about(POST, post.getId(), post.getTitle());
    }

    public static void about(Comment comment) {
        if (comment == null)
            return;
        about(COMMENT, comment.getId(), comment.getContent());
        add("postId", comment.getPostId());
    }

    public static void about(User user) {
        if (user != null)
            about(USER, user.getId(), StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername());
    }

    /** 空的不记 */
    public static void add(String key, Object value) {
        AdminNote note = CURRENT.get();
        if (note == null || value == null || value instanceof String text && text.isBlank())
            return;
        note.detail.put(key, value instanceof String text ? cut(text.trim(), VALUE_MAX) : value);
    }

    /** 其实什么都没变，或者动的是自己的东西，不用记 */
    public static void skip() {
        AdminNote note = CURRENT.get();
        if (note != null)
            note.skipped = true;
    }

    /** 不从表情符号中间切开 */
    private static String cut(String text, int max) {
        if (text == null || text.length() <= max)
            return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max);
    }
}
