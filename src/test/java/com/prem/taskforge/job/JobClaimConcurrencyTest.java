package com.prem.taskforge.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = "taskforge.worker.enabled=false")
class JobClaimConcurrencyTest {

    @Autowired
    private JobClaimService service;

    @Autowired
    private JobRepository repository;

    @BeforeEach
    void cleanTable() {
        repository.deleteAll();
    }

    @Test
    void noJobIsClaimedTwice() throws Exception {
        int jobCount = 20;
        int workerCount = 5;

        for (int i = 0; i < jobCount; i++) {
            Job job = new Job();
            job.setName("job-" + i);
            repository.save(job);
        }

        Queue<Long> claimedIds = new ConcurrentLinkedQueue<>();
        CountDownLatch startSignal = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(workerCount);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();

        for (int w = 0; w < workerCount; w++) {
            String workerId = "worker-" + w;
            futures.add(pool.submit(() -> {
                startSignal.await();
                while (true) {
                    Optional<Job> job = service.claimNext(workerId);
                    if (job.isEmpty()) {
                        break;
                    }
                    claimedIds.add(job.get().getId());
                }
                return null;
            }));
        }

        startSignal.countDown(); // all workers start at the same moment
        for (java.util.concurrent.Future<?> f : futures) {
            f.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();

        Set<Long> distinct = claimedIds.stream().collect(Collectors.toSet());
        assertEquals(jobCount, claimedIds.size(), "every job should be claimed once");
        assertEquals(jobCount, distinct.size(), "no job should be claimed twice");
    }
}