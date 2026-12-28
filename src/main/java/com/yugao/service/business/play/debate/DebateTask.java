package com.yugao.service.business.play.debate;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 到时间的辩论，把结果告诉参加的人。 */
@Component
@RequiredArgsConstructor
public class DebateTask {

    private final DebatePlay debate;

    @Scheduled(initialDelayString = "PT50S", fixedDelayString = "PT1M")
    public void run() {
        debate.finishDue();
    }
}
