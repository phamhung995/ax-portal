package com.furelise.skillmanagement.gamification.scheduler;

import com.furelise.skillmanagement.skillrequest.service.BountyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Nightly bounty evaluation (BA FR-B7): 03:00 Asia/Ho_Chi_Minh, every
 * ACTIVE bounty is evaluated in its own transaction (one failure never
 * stops the job) — overdue eligible claims auto-award, expired stakes
 * refund. The same evaluation also runs lazily on request detail reads.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BountyScheduler {

    private final BountyService bountyService;

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Ho_Chi_Minh")
    public void evaluateActiveBounties() {
        Instant now = Instant.now();
        for (Long requestId : bountyService.activeBountyRequestIds()) {
            try {
                bountyService.evaluateBounty(requestId, now);
            } catch (Exception e) {
                log.warn("Bounty evaluation failed for request {}: {}",
                        requestId, e.getMessage());
            }
        }
    }
}
