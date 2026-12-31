package com.prem.taskforge.job;

import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "taskforge.worker.enabled", havingValue = "true", matchIfMissing = true)
public class JobWorker {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(JobWorker.class);

    private final JobClaimService service;
    // Unique for every running copy of the app
    private final String workerId = "worker-" + UUID.randomUUID();

    private final WebhookClient webhooks;

    public JobWorker(JobClaimService service, WebhookClient webhooks) {
        this.webhooks = webhooks;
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
        // Keep legacy jobs as explicit no-ops. Never hold a DB lock during HTTP.
        WebhookClient.Result result = job.channel() == Job.Channel.WEBHOOK && job.getUrl() == null
                ? new WebhookClient.Result(true, "No webhook configured")
                : webhooks.send(job);
        service.finish(job.getId(), workerId, result);
        log.info("job={} worker={} attempt={} result={}", job.getId(), workerId, job.getAttempts()+1, result.message());
    }
}
