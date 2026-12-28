package com.prem.taskforge.job;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "jobs")
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private JobStatus status = JobStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Priority priority = Priority.NORMAL;

    // who claimed this job, and when
    @Column
    private String workerId;

    @Column
    private Instant startedAt;

    // retry tracking
    @Column(nullable = false, columnDefinition = "integer not null default 0")
    private int retryCount = 0;

    @Column(nullable = false, columnDefinition = "integer not null default 3")
    private int maxRetries = 3;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public JobStatus getStatus() {
        return status;
    }

    public Priority getPriority() {
        return priority;
    }

    public void setPriority(Priority priority) {
        this.priority = priority;
    }

    public String getWorkerId() {
        return workerId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public boolean canMoveTo(JobStatus next) {
        return switch (status) {
            case PENDING -> next == JobStatus.RUNNING || next == JobStatus.CANCELLED;
            case RUNNING -> next == JobStatus.SUCCEEDED || next == JobStatus.FAILED;
            case FAILED -> next == JobStatus.PENDING;
            case SUCCEEDED, CANCELLED -> false;
        };
    }

    public void claim(String workerId) {
        moveTo(JobStatus.RUNNING);
        this.workerId = workerId;
        this.startedAt = Instant.now();
    }

    // Called when a RUNNING job fails. Returns true if it will be retried.
    public boolean recordFailure() {
        moveTo(JobStatus.FAILED);
        retryCount++;
        if (retryCount <= maxRetries) {
            moveTo(JobStatus.PENDING); // allowed: FAILED -> PENDING
            workerId = null;
            startedAt = null;
            return true;
        }
        return false; // out of retries, stays FAILED
    }

    public void moveTo(JobStatus next) {
        if (!canMoveTo(next)) {
            throw new IllegalStateException("Cannot move from " + status + " to " + next);
        }
        status = next;
    }
        private static final int MAX_ATTEMPTS = 3;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int attempts = 0;

    public int getAttempts() {
        return attempts;
    }

    public void fail() {
        moveTo(JobStatus.FAILED);
        attempts++;
        if (attempts < MAX_ATTEMPTS) {
            moveTo(JobStatus.PENDING); // back in the queue
            workerId = null;
            startedAt = null;
        }
    }
}