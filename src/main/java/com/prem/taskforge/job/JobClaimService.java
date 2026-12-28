package com.prem.taskforge.job;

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
    public void markSucceeded(Long jobId) {
        Job job = repository.findById(jobId).orElseThrow();
        job.moveTo(JobStatus.SUCCEEDED);
        repository.save(job);
    }

    @Transactional
    public boolean markFailed(Long jobId) {
        Job job = repository.findById(jobId).orElseThrow();
        boolean willRetry = job.recordFailure();
        repository.save(job);
        return willRetry;
    }
}