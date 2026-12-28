package com.yugao.service.business.play.bounty;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 到期的悬赏自动给出去或退回。 */
@Component
@RequiredArgsConstructor
public class BountyTask {

    private final BountyPlay bounty;

    @Scheduled(initialDelayString = "PT40S", fixedDelayString = "PT1M")
    public void run() {
        bounty.settleDue();
    }
}
