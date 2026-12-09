package com.prem.taskforge.job;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/jobs")
public class JobController {

    private final JobRepository repository;

    public JobController(JobRepository repository) {
        this.repository = repository;
    }

    record CreateJobRequest(String name, Priority priority) {}

    record JobResponse(Long id, String name, Priority priority, JobStatus status) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse create(@RequestBody CreateJobRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job name is required");
        }
        Job job = new Job();
        job.setName(request.name());
        if (request.priority() != null) {
            job.setPriority(request.priority());
        }
        job = repository.save(job);
        return toResponse(job);
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable Long id) {
        Job job = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));
        return toResponse(job);
    }

    private JobResponse toResponse(Job job) {
        return new JobResponse(job.getId(), job.getName(), job.getPriority(), job.getStatus());
    }
}