package com.yugao.netty.handler;

import com.yugao.domain.websocket.WsMessage;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.netty.dispatcher.ChatMessageDispatcher;
import com.yugao.netty.registry.ChannelRegistry;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.business.session.SessionService;
import com.yugao.util.serialize.SerializeUtil;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.util.AttributeKey;
import com.yugao.service.limiter.ActionLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import java.time.Duration;

@Component
@Scope("prototype") // 每次请求创建新的实例
@RequiredArgsConstructor
public class WebSocketHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {

    private final WsUtil wsUtil;
    private final ChannelRegistry channelRegistry;
    private final SessionService sessionService;
    private final ChatMessageDispatcher chatMessageDispatcher;
    private final ActionLimiter limiter;

    static final int MAX_PER_MINUTE = 600;


    @Override
    protected void channelRead0(ChannelHandlerContext ctx, TextWebSocketFrame msg) {


        String deviceId = (String) ctx.channel().attr(AttributeKey.valueOf("deviceId")).get();
        String userId = (String) ctx.channel().attr(AttributeKey.valueOf("userId")).get();
        if(!sessionService.isDeviceSessionExist(Long.parseLong(userId), deviceId)){
            System.out.println("❌ 连接已失效，断开连接：" + ctx.channel().id());
            // 移除全局map中的channel实例
            channelRegistry.removeByChannel(ctx.channel());
            ctx.close();
            return;
        }
        // 发一条私信要占三次：连上、内容、心跳。多到这个数的只会是脚本
        if (limiter.hit("socket", userId, MAX_PER_MINUTE, Duration.ofMinutes(1)) > 0) {
            ctx.close();
            return;
        }
        String text = msg.text();
        WsMessage message = SerializeUtil.fromJson(text, WsMessage.class);
        String type = message.getType();

        switch (type) {
            case "ping":
//                System.out.println("收到心跳：" + text);
                wsUtil.sendMsg(userId, WsMessageTypeEnum.HEARTBEAT, null);
                break;
            case "chat":
                chatMessageDispatcher.dispatchChatMessage(userId, message.getContent());
                break;
            default:
                System.out.println("未识别的消息类型: " + type);
        }
    }

    @Override
    public void handlerAdded(ChannelHandlerContext ctx) {
        System.out.println("🟢 新连接：" + ctx.channel().id());
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        channelRegistry.removeByChannel(ctx.channel());
        System.out.println("🔴 连接断开：" + ctx.channel().id());
    }

}
