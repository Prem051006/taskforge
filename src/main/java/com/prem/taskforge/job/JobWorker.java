package com.prem.taskforge.job;

import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "taskforge.worker.enabled", havingValue = "true", matchIfMissing = true)
public class JobWorker {

    private final JobClaimService service;
    private final String workerId = "worker-1";

    public JobWorker(JobClaimService service) {
        this.service = service;
    }

    // Runs every 2 seconds, after the previous run has finished
    @Scheduled(fixedDelay = 2000)
    public void poll() {
        Optional<Job> claimed = service.claimNext(workerId);
        if (claimed.isEmpty()) {
            return;
        }
        Job job = claimed.get();
        System.out.println(workerId + " started job " + job.getId() + " (" + job.getName() + ")");
        try {
            if (job.getName().contains("fail")) {
                throw new RuntimeException("Simulated failure");
            }
            Thread.sleep(3000); // pretend to do work
            service.markSucceeded(job.getId());
            System.out.println(workerId + " finished job " + job.getId());

            } catch (Exception e) {
    boolean willRetry = service.markFailed(job.getId());
    System.out.println(workerId + " failed job " + job.getId()
            + (willRetry ? " (will retry)" : " (out of retries)"));
}
    }
}