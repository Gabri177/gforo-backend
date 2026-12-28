package com.yugao.netty.open;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.filter.TokenAuthenticationFilter;
import com.yugao.service.business.open.OpenEvents;
import com.yugao.service.limiter.VisitorAddress;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PongWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerHandshaker;
import io.netty.handler.codec.http.websocketx.WebSocketServerHandshakerFactory;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.concurrent.ScheduledFuture;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.StreamSupport;

/**
 * 和网页的私信用同一个端口，按网址分开：/open/v1/stream 归这里，别的照旧交给后面。
 * 令牌放在 Authorization 里，或者连上以后第一条消息发 {"type":"auth","token":"gf_…"}。不能写在网址里，网址会留在各处的日志里。
 */
@Component
@ChannelHandler.Sharable
@RequiredArgsConstructor
public class OpenStreamHandshake extends ChannelInboundHandlerAdapter {

    public static final String PATH = "/open/v1/stream";
    private static final int AUTH_SECONDS = 10;
    /** 每 25 秒会问一声，对方会自动回。这么久一声没回，就是不在了 */
    private static final int IDLE_SECONDS = 70;
    private static final int MOST_SAID = 500;

    private final OpenStreams streams;
    private final ObjectMapper json;
    private final VisitorAddress visitorAddress;

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) {
        if (!(message instanceof FullHttpRequest request) || !new QueryStringDecoder(request.uri()).path().equals(PATH)) {
            ctx.pipeline().remove(this);
            ctx.fireChannelRead(message);
            return;
        }
        try {
            List<String> since = new QueryStringDecoder(request.uri()).parameters().get("since");
            String token = TokenAuthenticationFilter.tokenIn(request.headers().get(HttpHeaderNames.AUTHORIZATION));
            WebSocketServerHandshaker shaker = new WebSocketServerHandshakerFactory("ws://" + request.headers().get(HttpHeaderNames.HOST) + PATH, null, true, 8192).newHandshaker(request);
            if (shaker == null) {
                WebSocketServerHandshakerFactory.sendUnsupportedVersionResponse(ctx.channel());
                return;
            }
            // 后面那些是给网页私信用的，这条连接用不上
            ChannelPipeline pipeline = ctx.pipeline();
            while (pipeline.last() != this)
                pipeline.removeLast();
            pipeline.addLast(new IdleStateHandler(IDLE_SECONDS, 0, 0));
            pipeline.addLast(new Listener(since == null || since.isEmpty() ? null : since.get(0), token, addressOf(ctx.channel(), request)));
            shaker.handshake(ctx.channel(), request);
            pipeline.remove(this);
        } finally {
            request.release();
        }
    }

    private String addressOf(Channel channel, FullHttpRequest request) {
        String peer = channel.remoteAddress() instanceof InetSocketAddress address && address.getAddress() != null ? address.getAddress().getHostAddress() : null;
        return visitorAddress.pick(request.headers().getAll("X-Forwarded-For"), peer);
    }

    /** 连上以后，对方先发一次令牌，再可以说正在看哪里，别的都不用理。 */
    private final class Listener extends SimpleChannelInboundHandler<WebSocketFrame> {

        private final String since, address;
        private String token;
        private boolean joined;
        private ScheduledFuture<?> waiting;

        private Listener(String since, String token, String address) {
            this.since = since;
            this.address = address;
            this.token = token;
        }

        @Override
        public void handlerAdded(ChannelHandlerContext ctx) {
            if (token != null)
                ctx.executor().execute(() -> join(ctx, token));
            else
                waiting = ctx.executor().schedule(() -> OpenStreams.close(ctx.channel(), OpenStreams.BAD_TOKEN, "missing_token"), AUTH_SECONDS, TimeUnit.SECONDS);
        }

        private void join(ChannelHandlerContext ctx, String given) {
            joined = true;
            token = null;
            if (waiting != null)
                waiting.cancel(false);
            streams.join(ctx.channel(), given, since, address);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, WebSocketFrame frame) {
            if (frame instanceof PingWebSocketFrame)
                ctx.writeAndFlush(new PongWebSocketFrame(frame.content().retain()));
            else if (frame instanceof CloseWebSocketFrame)
                ctx.close();
            else if (!joined && frame instanceof TextWebSocketFrame text)
                join(ctx, tokenIn(text.text()));
            else if (frame instanceof TextWebSocketFrame text && text.content().readableBytes() <= MOST_SAID)
                look(ctx, text.text());
        }

        /** {"type":"look","boards":[3],"posts":[12]}：人正开着哪里。别的不认识，不理 */
        private void look(ChannelHandlerContext ctx, String text) {
            try {
                JsonNode said = json.readTree(text);
                if (!"look".equals(said.path("type").asText()))
                    return;
                List<Long> boards = numbers(said.path("boards")), posts = numbers(said.path("posts"));
                if (boards.size() + posts.size() <= OpenEvents.Looking.MOST)
                    streams.look(ctx.channel(), new OpenEvents.Looking(boards, posts));
            } catch (IOException e) {
                // 看不懂的不理
            }
        }

        private List<Long> numbers(JsonNode list) {
            return StreamSupport.stream(list.spliterator(), false).filter(JsonNode::canConvertToLong).map(JsonNode::asLong).distinct().toList();
        }

        /** 看不懂的当成没给令牌，查的时候自然会回绝 */
        private String tokenIn(String text) {
            try {
                JsonNode said = json.readTree(text);
                return "auth".equals(said.path("type").asText()) ? said.path("token").asText(null) : null;
            } catch (IOException e) {
                return null;
            }
        }

        @Override
        public void channelWritabilityChanged(ChannelHandlerContext ctx) {
            streams.writable(ctx.channel());
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (event instanceof IdleStateEvent)
                ctx.close();
            else
                super.userEventTriggered(ctx, event);
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            ctx.close();
        }
    }
}
