package com.yugao.netty.open;

import com.yugao.security.TokenUser;
import com.yugao.service.business.open.OpenEvents;
import io.netty.channel.Channel;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** 一条连接：是谁的、收到哪里了。 */
class OpenStream {

    final Channel channel;
    final OpenEvents.Progress progress;
    final long since = System.nanoTime();
    /** 被叫醒了几次还没处理，0 是闲着 */
    final AtomicInteger wanted = new AtomicInteger();
    volatile TokenUser user;
    /** 人正开着什么，查过的 */
    volatile OpenEvents.Looking looking = OpenEvents.Looking.NOWHERE;
    /** 对方刚说的，还没查。说得再快也只留最后一次 */
    final AtomicReference<OpenEvents.Looking> wish = new AtomicReference<>();
    /** 从什么时候开始收不下，0 是没有 */
    volatile long stuckSince;
    /** 从哪里连来的，和上次记“最近使用”的时间 */
    final String address;
    volatile long usedAt = System.currentTimeMillis();

    OpenStream(Channel channel, TokenUser user, OpenEvents.Progress progress, String address) {
        this.address = address;
        this.channel = channel;
        this.user = user;
        this.progress = progress;
    }
}
