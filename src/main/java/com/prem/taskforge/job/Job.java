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

    // Existing jobs remain unassigned and invisible to all dashboard users.
    private String ownerName;

    void assignTo(String username) {
        ownerName = username;
    }

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private JobStatus status = JobStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Priority priority = Priority.NORMAL;

    // How many times this job has failed
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int attempts = 0;

    // Optional: this job waits until that job has SUCCEEDED
    @Column
    private Long dependsOnId;

    private static final int MAX_ATTEMPTS = 3;

    // Who claimed this job, and when
    @Column
    private String workerId;

    @Column
    private Instant startedAt;

    // Null keeps existing jobs eligible immediately.
    private Instant runAt;

    enum Cadence { ONCE, DAILY, WEEKLY, MONTHLY }
    enum Channel { WEBHOOK, TELEGRAM, EMAIL }
    @Enumerated(EnumType.STRING)
    private Cadence cadence = Cadence.ONCE;
    @Enumerated(EnumType.STRING)
    private Channel channel = Channel.WEBHOOK;
    private Instant anchorAt;

    Cadence cadence() { return cadence; }
    Channel channel() { return channel; }
    String owner() { return ownerName; }

    void configure(Cadence repeat, Channel delivery) {
        if (delivery != null) channel = delivery;
        if (repeat != null && repeat != Cadence.ONCE) {
            cadence = repeat;
            anchorAt = runAt == null ? Instant.now() : runAt;
            runAt = anchorAt;
        }
    }

    String deliveryKey() {
        return "taskforge-" + id + (cadence == Cadence.ONCE ? "" : "-" + runAt.getEpochSecond());
    }

    // Anchor calendar months to the original date, including after short months.
    void complete(Instant now) {
        moveTo(JobStatus.SUCCEEDED);
        if (cadence == Cadence.ONCE) return;
        var start = anchorAt.atZone(java.time.ZoneOffset.UTC);
        var unit = switch (cadence) {
            case MONTHLY -> java.time.temporal.ChronoUnit.MONTHS;
            case WEEKLY -> java.time.temporal.ChronoUnit.WEEKS;
            default -> java.time.temporal.ChronoUnit.DAYS;
        };
        Instant cutoff = now.isAfter(runAt) ? now : runAt;
        long n = unit.between(start, cutoff.atZone(java.time.ZoneOffset.UTC));
        do {
            runAt = start.plus(++n, unit).toInstant();
        } while (!runAt.isAfter(cutoff));
        attempts = 0;
        startedAt = null;
        workerId = null;
        status = JobStatus.PENDING;
    }

    @Column(length = 2048)
    private String url;
    private String lastResult;
    private Instant lastAttemptAt;

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getLastResult() { return lastResult; }
    public Instant getLastAttemptAt() { return lastAttemptAt; }

    void recordResult(String result) {
        lastResult = result;
        lastAttemptAt = Instant.now();
    }

    public Instant getRunAt() {
        return runAt;
    }

    public void setRunAt(Instant runAt) {
        this.runAt = runAt;
    }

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

    public int getAttempts() {
        return attempts;
    }

    public Long getDependsOnId() {
        return dependsOnId;
    }

    public void setDependsOnId(Long dependsOnId) {
        this.dependsOnId = dependsOnId;
    }

    public String getWorkerId() {
        return workerId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public boolean canMoveTo(JobStatus next) {
        return switch (status) {
            case PENDING -> next == JobStatus.RUNNING || next == JobStatus.CANCELLED;
            case RUNNING -> next == JobStatus.SUCCEEDED || next == JobStatus.FAILED;
            case FAILED -> attempts < MAX_ATTEMPTS && next == JobStatus.PENDING;
            case SUCCEEDED, CANCELLED -> false;
        };
    }

    // Count the failure; go back to the queue if attempts are left
    public void fail() {
        moveTo(JobStatus.FAILED);
        attempts++;
        if (attempts < MAX_ATTEMPTS) {
            moveTo(JobStatus.PENDING);
            workerId = null;
            startedAt = null;
        }
    }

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
