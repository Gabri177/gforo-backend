package com.yugao.event;

import com.yugao.mapper.event.EventDoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 同一件事只办一次。办的结果和“办过了”一起存，要么都有，要么都没有。 */
@Component
@RequiredArgsConstructor
public class Once {

    private final EventDoneMapper mapper;

    /** 办过了就什么也不做，返回 false。work 报错时都不算，可以再来。 */
    @Transactional(rollbackFor = Throwable.class)
    public boolean run(String eventId, Runnable work) {
        if (mapper.begin(eventId) == 0)
            return false;
        work.run();
        return true;
    }

    @Scheduled(initialDelayString = "PT10M", fixedDelayString = "PT1H")
    public void forget() {
        while (mapper.forget() == 5000) Thread.yield();
    }
}
