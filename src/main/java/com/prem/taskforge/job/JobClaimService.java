package com.prem.taskforge.job;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobClaimService {

    private final JobRepository repository;

    public JobClaimService(JobRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Optional<Job> claimNext(String workerId) {
        Optional<Job> next = repository.findNextPending();
        next.ifPresent(job -> {
            job.claim(workerId);
            repository.save(job);
        });
        return next;
    }

    @Transactional
    public void markSucceeded(Long jobId, String workerId) {
        Job job = repository.findByIdForUpdate(jobId).orElseThrow();
        if (ownedBy(job, workerId)) {
            job.complete(Instant.now());
        }
    }

    @Transactional
    public void markFailed(Long jobId, String workerId) {
        Job job = repository.findByIdForUpdate(jobId).orElseThrow();
        if (ownedBy(job, workerId)) {
            job.fail();
        }
    }

    // Crash recovery: treat a stuck job as a failed attempt
    @Transactional
    public int recoverStuck(Duration timeout) {
        List<Job> stuck = repository.findStuck(Instant.now().minus(timeout));
        stuck.forEach(job -> {
            job.recordResult("Worker timed out");
            repository.recordRun(job.getId(), false, "Worker timed out");
            job.fail();
        });
        return stuck.size();
    }

    @Transactional
    public void finish(Long id, String workerId, WebhookClient.Result result) {
        Job job = repository.findByIdForUpdate(id).orElseThrow();
        if (!ownedBy(job, workerId)) return;
        job.recordResult(result.message());
        repository.recordRun(id, result.success(), result.message());
        if (result.success()) job.complete(Instant.now());
        else job.fail();
    }

    // A slow worker must not change a job that was taken away from it
    private boolean ownedBy(Job job, String workerId) {
        return job.getStatus() == JobStatus.RUNNING && workerId.equals(job.getWorkerId());
    }
}
