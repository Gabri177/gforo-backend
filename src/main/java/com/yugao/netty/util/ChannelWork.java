package com.yugao.netty.util;

import com.yugao.util.concurrent.Lanes;
import io.netty.channel.ChannelHandlerContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 收到的消息要查 Redis 和数据库，不能占着 Netty 的线程，不然一个人慢，别人都得等。
 * 同一条连接的按收到的顺序办，不同的连接同时办。
 */
@Slf4j
@Component
public class ChannelWork {

    /** 发得太快，来不及办的，超过这么多就断开 */
    private static final int MAX_WAITING = 100;

    private final Lanes lanes = new Lanes("socket");

    public boolean run(ChannelHandlerContext ctx, Runnable task) {
        boolean accepted = lanes.offer(ctx.channel().id(), () -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                log.warn("WebSocket 的消息没办成，断开：{}", e.toString());
                ctx.close();
            }
        }, MAX_WAITING);
        if (!accepted) ctx.close();
        return accepted;
    }
}
