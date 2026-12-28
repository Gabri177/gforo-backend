package com.yugao.netty.server;

import lombok.extern.slf4j.Slf4j;
import com.yugao.netty.initializer.WebSocketChannelInitializer;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class WebSocketServer {

    private final int port = 8081;

    @Autowired
    private WebSocketChannelInitializer webSocketChannelInitializer;

    // 只收发，不做事（见 ChannelWork），几个线程就够
    private final EventLoopGroup boss = new NioEventLoopGroup(1);
    private final EventLoopGroup worker = new NioEventLoopGroup(Math.min(4, Runtime.getRuntime().availableProcessors()));

    @PostConstruct
    public void start() {
        try {
            ServerBootstrap bootstrap = new ServerBootstrap()
                    .group(boss, worker)
                    .channel(NioServerSocketChannel.class)
                    .childHandler(webSocketChannelInitializer);

            bootstrap.bind("0.0.0.0", port).sync();
            log.info("WebSocket 在 {} 端口", port);
        } catch (Exception e) {
            log.error("WebSocket 没能启动", e);
        }
    }

    @PreDestroy
    public void stop() {
        boss.shutdownGracefully();
        worker.shutdownGracefully();
    }

}
