package com.prem.taskforge.job;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/jobs")
public class JobController {

    // temporary storage until we add a database
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);

    // what we send back to the user
    record JobResponse(long id, JobStatus status) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse create() {
        long id = nextId.getAndIncrement();
        Job job = new Job();
        jobs.put(id, job);
        return new JobResponse(id, job.getStatus());
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable long id) {
        Job job = jobs.get(id);
        if (job == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found");
        }
        return new JobResponse(id, job.getStatus());
    }
}