package com.prem.taskforge.job;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/jobs")
public class JobController {

    private final JobRepository repository;

    public JobController(JobRepository repository) {
        this.repository = repository;
    }

    record JobResponse(Long id, JobStatus status) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse create() {
        Job job = repository.save(new Job());
        return new JobResponse(job.getId(), job.getStatus());
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable Long id) {
        Job job = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));
        return new JobResponse(job.getId(), job.getStatus());
    }
}