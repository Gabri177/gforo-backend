package com.yugao.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.event.Event;
import com.yugao.util.concurrent.AfterCommit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 把一件事交给后台去办，马上就返回，不会报错，也不会拖住正在做的事。
 * 在事务里调用时，等存好了才交出去；没存成就不交。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventProducer {

    private final EventQueue queue;
    private final EventWorker worker;
    private final ObjectMapper objectMapper;

    /** 这个话题的事一件接一件，按顺序办。 */
    public void send(String topic, Event<?> event) {
        send(topic, "", event);
    }

    /** key 相同的按顺序办，不同的同时办。一般用这件事是关于谁的。 */
    public void send(String topic, String key, Event<?> event) {
        if (event.getEventId() == null)
            event.setEventId(UUID.randomUUID().toString());
        if (event.getTimestamp() == 0)
            event.setTimestamp(System.currentTimeMillis());
        AfterCommit.run(() -> put(topic, key, event));
    }

    private void put(String topic, String key, Event<?> event) {
        try {
            queue.add(topic, key, objectMapper.writeValueAsString(event));
        } catch (Exception e) {
            // 排不上队就在这台机器上直接办，不丢
            log.warn("{} {} 没排上队，就地办理：{}", topic, event.getEventId(), e.getMessage());
            worker.here(topic, key, event);
        }
    }
}
