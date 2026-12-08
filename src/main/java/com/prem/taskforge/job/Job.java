package com.prem.taskforge.job;

public class Job {

    // every new job starts as PENDING
    private JobStatus status = JobStatus.PENDING;

    public JobStatus getStatus() {
        return status;
    }

    // is the job allowed to go from its current status to "next"?
    public boolean canMoveTo(JobStatus next) {
        return switch (status) {
            case PENDING -> next == JobStatus.RUNNING || next == JobStatus.CANCELLED;
            case RUNNING -> next == JobStatus.SUCCEEDED || next == JobStatus.FAILED;
            case FAILED -> next == JobStatus.PENDING;
            case SUCCEEDED, CANCELLED -> false;
        };
    }

    // change the status, but only if the move is allowed
    public void moveTo(JobStatus next) {
        if (!canMoveTo(next)) {
            throw new IllegalStateException("Cannot move from " + status + " to " + next);
        }
        status = next;
    }
}