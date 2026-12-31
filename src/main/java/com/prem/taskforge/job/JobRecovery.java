package com.prem.taskforge.job;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "taskforge.worker.enabled", havingValue = "true", matchIfMissing = true)
public class JobRecovery {

    // Must be much longer than a normal job takes
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private final JobClaimService service;

    public JobRecovery(JobClaimService service) {
        this.service = service;
    }

    @Scheduled(fixedDelay = 10000)
    public void recover() {
        int count = service.recoverStuck(TIMEOUT);
        if (count > 0) {
            org.slf4j.LoggerFactory.getLogger(JobRecovery.class).warn("Recovered {} stuck jobs", count);
        }
    }
}
