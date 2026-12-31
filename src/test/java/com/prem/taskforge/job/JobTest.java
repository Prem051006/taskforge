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
        @Test
    void moveToChangesTheStatus() {
        Job job = new Job();
        job.moveTo(JobStatus.RUNNING);
        org.junit.jupiter.api.Assertions.assertEquals(JobStatus.RUNNING, job.getStatus());
    }

    @Test
    void moveToRejectsAnInvalidMove() {
        Job job = new Job();
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class,
                () -> job.moveTo(JobStatus.SUCCEEDED));
        org.junit.jupiter.api.Assertions.assertEquals(JobStatus.PENDING, job.getStatus());
    }

    @Test
    void failedJobIsRetriedOnlyThreeTimes() {
        Job job = new Job();
        for (int i = 0; i < 2; i++) {
            job.claim("w");
            job.fail();
            org.junit.jupiter.api.Assertions.assertEquals(JobStatus.PENDING, job.getStatus());
        }
        job.claim("w");
        job.fail();
        org.junit.jupiter.api.Assertions.assertEquals(JobStatus.FAILED, job.getStatus());
    }
}
