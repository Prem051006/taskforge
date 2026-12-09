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

    // NEW: who claimed this job, and when
    @Column
    private String workerId;

    @Column
    private Instant startedAt;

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

    // NEW
    public String getWorkerId() {
        return workerId;
    }

    // NEW
    public Instant getStartedAt() {
        return startedAt;
    }

    public boolean canMoveTo(JobStatus next) {
        return switch (status) {
            case PENDING -> next == JobStatus.RUNNING || next == JobStatus.CANCELLED;
            case RUNNING -> next == JobStatus.SUCCEEDED || next == JobStatus.FAILED;
            case FAILED -> next == JobStatus.PENDING;
            case SUCCEEDED, CANCELLED -> false;
        };
    }

    // NEW
    public void claim(String workerId) {
        moveTo(JobStatus.RUNNING);
        this.workerId = workerId;
        this.startedAt = Instant.now();
    }

    public void moveTo(JobStatus next) {
        if (!canMoveTo(next)) {
            throw new IllegalStateException("Cannot move from " + status + " to " + next);
        }
        status = next;
    }
}