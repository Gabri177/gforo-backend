package com.yugao.service.handler;

import com.yugao.constants.RedisKeyConstants;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 像素画布上每动一下，马上推给连着的人。谁都能连。
 * 每条是几个数：画布编号、第几版、x、y，后面是颜色，或者擦掉的宽和高。版本不连着，就是漏了，要重新取一次整张。
 */
@Component
public class PixelStream extends LiveStream {

    private static final String PAINTED = "painted", WIPED = "wiped";
    /** 正常只有网站的服务器来连，每台一条 */
    private static final int MAX_LISTENERS = 500;

    public PixelStream(StringRedisTemplate redis, RedisMessageListenerContainer container) {
        super(redis, container, RedisKeyConstants.PIXEL_STREAM, MAX_LISTENERS, 0);
    }

    /** 连接数到上限时返回 null。见 {@link LiveStream#joinPublic}。 */
    public SseEmitter join(Long user, String address, boolean ours) {
        return joinPublic(user, address, ours);
    }

    public void painted(long canvas, long version, int x, int y, int colour) {
        broadcast(PAINTED + "\n[" + canvas + "," + version + "," + x + "," + y + "," + colour + "]");
    }

    public void wiped(long canvas, long version, int x, int y, int width, int height) {
        broadcast(WIPED + "\n[" + canvas + "," + version + "," + x + "," + y + "," + width + "," + height + "]");
    }

    @Override
    protected void received(String text) {
        String[] parts = text.split("\n", 2);
        if (parts.length == 2) deliver(who -> true, parts[0], parts[1]);
    }
}
