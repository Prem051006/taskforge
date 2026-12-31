package com.prem.taskforge.job;

import com.prem.taskforge.PostgresTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@PostgresTest
@org.springframework.security.test.context.support.WithMockUser
class SchedulerTest {
    @Autowired JobRepository jobs;
    @Autowired JobClaimService service;
    @Autowired JobController controller;
    MockMvc api;

    @BeforeEach
    void reset() {
        jobs.deleteAll();
        api = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void futureJobWaitsAndCanBeCancelled() throws Exception {
        api.perform(post("/jobs").contentType("application/json").content("""
                {"name":" later ","priority":"HIGH","runAt":"2099-01-01T00:00:00Z"}
                """)).andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("later"));
        Long id = jobs.findAll().get(0).getId();
        assertEquals(Instant.parse("2099-01-01T00:00:00Z"), jobs.findById(id).orElseThrow().getRunAt());
        assertTrue(service.claimNext("one").isEmpty());
        api.perform(post("/jobs/{id}/cancel", id)).andExpect(status().isOk());
        api.perform(get("/jobs")).andExpect(jsonPath("$[0].status").value("CANCELLED"));
        api.perform(post("/jobs/{id}/cancel", id)).andExpect(status().isConflict());
        api.perform(post("/jobs/0/cancel")).andExpect(status().isNotFound());
    }

    @Test
    void recurringDeliveryIsRecordedAndRescheduled() throws Exception {
        api.perform(post("/jobs").contentType("application/json").content(
                "{\"name\":\"reminder\",\"cadence\":\"DAILY\"}")).andExpect(status().isCreated());
        Job job = service.claimNext("timer").orElseThrow();
        service.finish(job.getId(), "timer", new WebhookClient.Result(true,"HTTP 204"));
        Job next = jobs.findById(job.getId()).orElseThrow();
        assertEquals(JobStatus.PENDING,next.getStatus());
        assertNotEquals(job.deliveryKey(), next.deliveryKey());
        assertTrue(service.claimNext("timer").isEmpty());
        api.perform(get("/jobs/"+job.getId()+"/runs")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].success").value(true)).andExpect(jsonPath("$[0].finished").exists());
    }

    @Test
    void monthEndKeepsOriginalDay() {
        Job job = new Job();
        job.setRunAt(Instant.parse("2027-01-31T12:00:00Z"));
        job.configure(Job.Cadence.MONTHLY,null);
        job.claim("timer");
        job.complete(job.getRunAt());
        assertEquals(Instant.parse("2027-02-28T12:00:00Z"),job.getRunAt());
        job.claim("timer");
        job.complete(job.getRunAt());
        assertEquals(Instant.parse("2027-03-31T12:00:00Z"),job.getRunAt());
    }

    @Test
    void fullQueueRejectsNewWork() throws Exception {
        var batch = new java.util.ArrayList<Job>();
        for (int i = 0; i < 100; i++) {
            Job job = new Job();
            job.assignTo("user");
            job.setName("queued");
            batch.add(job);
        }
        jobs.saveAll(batch);
        api.perform(post("/jobs").contentType("application/json").content("{\"name\":\"extra\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        for (String body : new String[]{"{}", "{\"name\":\"  \"}",
                "{\"name\":\"" + "a".repeat(256) + "\"}",
                "{\"name\":\"bad\",\"runAt\":\"tomorrow\"}",
                "{\"name\":\"bad\",\"dependsOnId\":-1}"}) {
            api.perform(post("/jobs").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(0, jobs.count());
    }

    @Test
    void dueJobsRespectPriorityAndDependencies() {
        Job first = new Job();
        first.setName("first");
        jobs.save(first);
        Job dependent = new Job();
        dependent.setName("dependent");
        dependent.setPriority(Priority.HIGH);
        dependent.setDependsOnId(first.getId());
        jobs.save(dependent);
        Job due = new Job();
        due.setName("due");
        due.setRunAt(Instant.EPOCH);
        due.setPriority(Priority.HIGH);
        jobs.save(due);
        assertEquals(due.getId(), service.claimNext("a").orElseThrow().getId());
        assertEquals(first.getId(), service.claimNext("b").orElseThrow().getId());
        assertTrue(service.claimNext("c").isEmpty());
        service.markSucceeded(first.getId(), "b");
        assertEquals(dependent.getId(), service.claimNext("c").orElseThrow().getId());
    }

    @Test
    void recoveryRejectsLateCompletionAndStopsAfterThreeFailures() throws Exception {
        Job job = new Job();
        job.setName("retry");
        job.assignTo("user");
        Long id = jobs.save(job).getId();
        service.claimNext("old").orElseThrow();
        api.perform(post("/jobs/{id}/cancel", id)).andExpect(status().isConflict());
        assertEquals(0, service.recoverStuck(Duration.ofMinutes(1)));
        assertEquals(1, service.recoverStuck(Duration.ZERO));
        assertEquals(1, service.claimNext("new").orElseThrow().getAttempts());
        service.markSucceeded(id, "old");
        service.markFailed(id, "new");
        assertEquals(2, service.claimNext("new").orElseThrow().getAttempts());
        service.markFailed(id, "new");
        Job failed = jobs.findById(id).orElseThrow();
        assertEquals(JobStatus.FAILED, failed.getStatus());
        assertEquals(3, failed.getAttempts());
        assertTrue(service.claimNext("new").isEmpty());
    }
}
