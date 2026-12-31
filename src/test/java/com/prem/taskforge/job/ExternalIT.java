package com.prem.taskforge.job;

import com.prem.taskforge.PostgresTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Manual only. Sends a synthetic job ID to an HTTPS echo service.
@PostgresTest
class ExternalIT {
    @Test
    void echo(@Autowired JobRepository jobs, @Autowired JobClaimService service) {
        jobs.deleteAll();
        Job job = new Job();
        job.setName("echo");
        job.setUrl("https://httpbin.org/post");
        jobs.save(job);
        new JobWorker(service, new WebhookClient("httpbin.org")).poll();
        Job result = jobs.findById(job.getId()).orElseThrow();
        assertEquals(JobStatus.SUCCEEDED, result.getStatus(), result.getLastResult());
    }
}
