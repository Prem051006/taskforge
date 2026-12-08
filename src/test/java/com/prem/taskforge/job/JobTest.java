package com.prem.taskforge.job;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class JobTest {

    @Test
    void pendingJobCanStartRunning() {
        Job job = new Job();
        assertTrue(job.canMoveTo(JobStatus.RUNNING));
    }

    @Test
    void pendingJobCannotSucceedWithoutRunning() {
        Job job = new Job();
        assertFalse(job.canMoveTo(JobStatus.SUCCEEDED));
    }
}