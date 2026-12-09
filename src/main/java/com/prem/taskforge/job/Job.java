package com.prem.taskforge.job;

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

    // NEW
    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private JobStatus status = JobStatus.PENDING;

    // NEW
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Priority priority = Priority.NORMAL;

    public Long getId() {
        return id;
    }

    // NEW
    public String getName() {
        return name;
    }

    // NEW
    public void setName(String name) {
        this.name = name;
    }

    public JobStatus getStatus() {
        return status;
    }

    // NEW
    public Priority getPriority() {
        return priority;
    }

    // NEW
    public void setPriority(Priority priority) {
        this.priority = priority;
    }

    public boolean canMoveTo(JobStatus next) {
        return switch (status) {
            case PENDING -> next == JobStatus.RUNNING || next == JobStatus.CANCELLED;
            case RUNNING -> next == JobStatus.SUCCEEDED || next == JobStatus.FAILED;
            case FAILED -> next == JobStatus.PENDING;
            case SUCCEEDED, CANCELLED -> false;
        };
    }

    public void moveTo(JobStatus next) {
        if (!canMoveTo(next)) {
            throw new IllegalStateException("Cannot move from " + status + " to " + next);
        }
        status = next;
    }
}