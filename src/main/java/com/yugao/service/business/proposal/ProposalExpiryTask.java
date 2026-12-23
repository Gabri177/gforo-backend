package com.yugao.service.business.proposal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 到期没凑够的提议，自动结束并退砖。 */
@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class ProposalExpiryTask {

    private final BoardProposalService proposalService;

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT5M")
    public void run() {
        for (Long id : proposalService.findOverdue()) {
            try {
                proposalService.expire(id);
            } catch (RuntimeException e) {
                log.error("Failed to close board proposal {}", id, e);
            }
        }
    }
}
