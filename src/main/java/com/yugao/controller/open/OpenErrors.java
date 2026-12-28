package com.yugao.controller.open;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.service.limiter.Limits;
import com.yugao.vo.moderation.MuteVO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import java.io.IOException;

/** 开放接口的错误，每一种都有不会变的英文代号，程序按代号判断，message 只给人看。 */
public final class OpenErrors {

    public static final String PATH = "/api/open/v1";
    /** 给 agent 用的，见 {@link McpController}。和上面是同一批令牌 */
    public static final String MCP = "/api/mcp";

    /** 返回的内容。retryAfter 是还要等几秒，until 是禁言到什么时候，用不着时没有。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(String code, String message, Long retryAfter, String until) {
    }

    public record Body(Detail error) {
    }

    public record Kind(HttpStatus status, String code) {
    }

    private OpenErrors() {
    }

    static Kind of(ResultCodeEnum code) {
        return switch (code) {
            case USER_NOT_LOGIN, TOKEN_INVALID -> new Kind(HttpStatus.UNAUTHORIZED, "invalid_token");
            case TOKEN_SCOPE -> new Kind(HttpStatus.FORBIDDEN, "missing_scope");
            case NO_PERMISSION, USER_NOT_AUTHORIZED -> new Kind(HttpStatus.FORBIDDEN, "forbidden");
            case POST_NOT_FOUND, COMMENT_NOT_FOUND, COMMENT_ENTITY_NOT_FOUND, COMMENT_TARGET_NOT_FOUND, USER_NOT_FOUND, USER_DELETED,
                 BOARD_NOT_FOUND, BOARD_NOT_EXISTS, NO_SUCH_ENDPOINT, TOPIC_NOT_FOUND, FILE_NOT_FOUND, NOTIFICATION_NOT_FOUND -> new Kind(HttpStatus.NOT_FOUND, "not_found");
            case TOO_MANY_ACTIONS, TOO_SHORT_INTERVAL -> new Kind(HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
            case SAME_CONTENT -> new Kind(HttpStatus.CONFLICT, "duplicate_content");
            case WORD_NOT_ALLOWED -> new Kind(HttpStatus.UNPROCESSABLE_ENTITY, "content_not_allowed");
            case QUOTE_NOT_FOUND -> new Kind(HttpStatus.UNPROCESSABLE_ENTITY, "quote_not_found");
            case USER_MUTED -> new Kind(HttpStatus.FORBIDDEN, "muted");
            case POST_LOCKED -> new Kind(HttpStatus.FORBIDDEN, "post_locked");
            case BOARD_CLOSED -> new Kind(HttpStatus.FORBIDDEN, "board_closed");
            case BLOCKED, BLOCKED_BY_ME -> new Kind(HttpStatus.FORBIDDEN, "blocked");
            case FRIENDS_ONLY, NOT_FRIENDS -> new Kind(HttpStatus.FORBIDDEN, "not_friends");
            case CHAT_UNANSWERED -> new Kind(HttpStatus.FORBIDDEN, "waiting_for_reply");
            case FILE_TOO_LARGE -> new Kind(HttpStatus.PAYLOAD_TOO_LARGE, "file_too_large");
            case FILE_NEEDS_PIECES -> new Kind(HttpStatus.PAYLOAD_TOO_LARGE, "use_uploads");
            case FILE_QUOTA_EXCEEDED -> new Kind(HttpStatus.PAYLOAD_TOO_LARGE, "storage_full");
            case FILE_TYPE_NOT_ALLOWED -> new Kind(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "file_type_not_allowed");
            case IDEMPOTENCY_BUSY -> new Kind(HttpStatus.CONFLICT, "still_running");
            case IDEMPOTENCY_REUSED -> new Kind(HttpStatus.UNPROCESSABLE_ENTITY, "key_reused");
            case SQL_EXCEPTION, SQL_UPDATING_ERROR, SQL_TRANSACTION_ERROR, SYSTEM_EXCEPTION, UNKNOWN_EXCEPTION, SERIALIZATION_ERROR, REDIS_SAVING_ERROR ->
                    new Kind(HttpStatus.INTERNAL_SERVER_ERROR, "server_error");
            default -> new Kind(HttpStatus.BAD_REQUEST, "invalid_request");
        };
    }

    static Body body(String code, String message) {
        return new Body(new Detail(code, message, null, null));
    }

    static Body body(ResultCodeEnum code, Object data) {
        return new Body(new Detail(of(code).code(), code.getMessage(), data instanceof Limits.Wait wait ? (Long) wait.seconds() : null,
                data instanceof MuteVO mute ? mute.until() : null));
    }

    public static Body wrongPlace() {
        return body("wrong_place", "Access tokens only work under /open/v1 and /mcp");
    }

    public static Body unknownToken(boolean sent) {
        return sent ? body("invalid_token", "This token was revoked, has expired or never existed")
                : body("missing_token", "Send your token as: Authorization: Bearer gf_...");
    }

    /** 一次请求装不下。这时还不知道要去哪个接口，OpenExceptions 接不到，由 GlobalExceptionHandler 来回。 */
    public static Body needsPieces() {
        return body(ResultCodeEnum.FILE_NEEDS_PIECES, null);
    }

    public static Body busy() {
        return body("busy", "Too many requests at the moment. Try again in a few seconds");
    }

    public static Body tooLarge() {
        return body("too_large", "The request is too large");
    }

    /** 还没走到接口就要回绝时用。 */
    public static void write(HttpServletResponse response, ObjectMapper json, HttpStatus status, Body body) throws IOException {
        response.setStatus(status.value());
        if (status == HttpStatus.UNAUTHORIZED)
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        if (body.error().retryAfter() != null)
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(body.error().retryAfter()));
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(json.writeValueAsString(body));
    }

    public static void limited(HttpServletResponse response, ObjectMapper json, Limits.Wait wait) throws IOException {
        write(response, json, HttpStatus.TOO_MANY_REQUESTS, body(ResultCodeEnum.TOO_MANY_ACTIONS, wait));
    }

    public static boolean covers(String path) {
        return path.equals(PATH) || path.startsWith(PATH + "/") || path.equals(MCP);
    }
}
