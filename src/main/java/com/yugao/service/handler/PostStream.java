package com.yugao.service.handler;

import com.yugao.service.business.anonymous.Anonymity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.converter.UserConverter;
import com.yugao.domain.post.DiscussPost;
import com.yugao.vo.post.NewPostVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 有新帖或帖子被删时，马上推给连着的人。谁都能连。 */
@Slf4j
@Component
public class PostStream extends LiveStream {

    public static final String CREATED = "created";
    public static final String DELETED = "deleted";
    /** 正常只有网站的服务器来连，每台一条 */
    private static final int MAX_LISTENERS = 500;

    private final ObjectMapper objectMapper;
    private final UserHandler userHandler;
    private final Anonymity anonymity;

    public PostStream(StringRedisTemplate redis, RedisMessageListenerContainer container, ObjectMapper objectMapper, UserHandler userHandler, Anonymity anonymity) {
        super(redis, container, RedisKeyConstants.POST_STREAM, MAX_LISTENERS, 0);
        this.objectMapper = objectMapper;
        this.userHandler = userHandler;
        this.anonymity = anonymity;
    }

    /** 连接数到上限时返回 null。见 {@link LiveStream#joinPublic}。 */
    public SseEmitter join(Long user, String address, boolean ours) {
        return joinPublic(user, address, ours);
    }

    public void created(DiscussPost post) {
        try {
            send(CREATED, new NewPostVO(post.getId(), post.getBoardId(), anonymity.hides(post.getId()) ? null : UserConverter.toSimpleVO(userHandler.getUser(post.getUserId()))));
        } catch (Exception e) {
            log.warn("新帖推送失败：{}", e.getMessage());
        }
    }

    public void deleted(Long postId) {
        try {
            send(DELETED, new NewPostVO(postId, null, null));
        } catch (Exception e) {
            log.warn("删帖推送失败：{}", e.getMessage());
        }
    }

    private void send(String event, NewPostVO post) throws JsonProcessingException {
        broadcast(event + "\n" + objectMapper.writeValueAsString(post));
    }

    @Override
    protected void received(String text) {
        String[] parts = text.split("\n", 2);
        if (parts.length == 2) deliver(who -> true, parts[0], parts[1]);
    }
}
