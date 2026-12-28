package com.yugao.netty.util;

import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.websocket.WsMessage;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.netty.registry.ChannelRegistry;
import com.yugao.util.serialize.SerializeUtil;
import io.netty.channel.Channel;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 往连着的人那里发消息。
 * 连在这台后端上的直接发，连在别的后端上的经过 Redis 转告，所以后端开几台都收得到。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WsUtil implements MessageListener {

    /** user 是空的表示所有人；device 有值时，是要断开这个设备的连接，不是发消息 */
    record Relayed(String from, String user, String device, String type, String content) {}

    private final ChannelRegistry channelRegistry;
    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;
    private final String me = UUID.randomUUID().toString();

    @EventListener(ApplicationReadyEvent.class)
    public void listen() {
        container.addMessageListener(this, new ChannelTopic(RedisKeyConstants.SOCKET_RELAY));
    }

    public void sendMsgToAll(WsMessageTypeEnum type, Object content) {
        tell(new Relayed(me, null, null, type.getCode(), text(content)));
    }

    public void sendMsg(String userId, WsMessageTypeEnum type, Object content) {
        tell(new Relayed(me, userId, null, type.getCode(), text(content)));
    }

    /** 只回给这一条连接，比如心跳。 */
    public void reply(Channel channel, WsMessageTypeEnum type, Object content) {
        write(channel, type.getCode(), text(content));
    }

    /** 这个设备退出登录了，不管连在哪台后端上，都断开。 */
    public void disconnect(String userId, String deviceId) {
        tell(new Relayed(me, userId, deviceId, null, null));
    }

    private void tell(Relayed message) {
        here(message);
        try {
            redis.convertAndSend(RedisKeyConstants.SOCKET_RELAY, SerializeUtil.toJson(message));
        } catch (Exception e) {
            log.warn("没能转告别的后端：{}", e.getMessage());
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        Relayed relayed = SerializeUtil.fromJson(new String(message.getBody(), StandardCharsets.UTF_8), Relayed.class);
        if (!me.equals(relayed.from())) here(relayed);
    }

    private void here(Relayed message) {
        if (message.device() != null)
            channelRegistry.remove(message.user(), message.device());
        else (message.user() == null ? channelRegistry.getAllChannels() : channelRegistry.getUserChannels(message.user()))
                .forEach(channel -> write(channel, message.type(), message.content()));
    }

    private static String text(Object content) {
        return content == null ? "" : content.toString();
    }

    private static void write(Channel channel, String type, String content) {
        if (!channel.isActive()) return;
        WsMessage message = new WsMessage();
        message.setType(type);
        message.setContent(content);
        message.setTimeStamp(String.valueOf(System.currentTimeMillis()));
        channel.writeAndFlush(new TextWebSocketFrame(SerializeUtil.toJson(message)));
    }
}
