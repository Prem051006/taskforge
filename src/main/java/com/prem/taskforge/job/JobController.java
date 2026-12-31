package com.prem.taskforge.job;

import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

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
@RequestMapping({"/jobs", "/api/jobs"})
public class JobController {

    private String owner() {
        return org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication().getName();
    }

    private final JobRepository repository;

    private final WebhookClient webhooks;

    public JobController(JobRepository repository, WebhookClient webhooks) {
        this.webhooks = webhooks;
        this.repository = repository;
    }

    record CreateJobRequest(String name, Priority priority, Long dependsOnId, Instant runAt, String url,
                            Job.Cadence cadence, Job.Channel channel) {}

    record JobResponse(Long id, String name, Priority priority, JobStatus status,
                       int attempts, Long dependsOnId, Instant runAt, String lastResult, Instant lastAttemptAt,
                       Job.Cadence cadence, Job.Channel channel) {}

    @GetMapping("/channels")
    public List<Job.Channel> channels() {
        return java.util.Arrays.stream(Job.Channel.values()).filter(c -> webhooks.enabled(c, owner())).toList();
    }

    @GetMapping("/{id}/runs")
    public List<JobRepository.Run> runs(@PathVariable Long id) {
        get(id);
        return repository.history(id, owner());
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse create(@RequestBody CreateJobRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job name is required");
        }
        String name = request.name().strip();
        if (name.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name exceeds 255 characters");
        }
        Job job = new Job();
        job.assignTo(owner());
        job.setName(name);
        job.setRunAt(request.runAt());
        job.configure(request.cadence(), request.channel());
        if (!webhooks.enabled(job.channel(), owner()) ||
                (job.channel() != Job.Channel.WEBHOOK && request.url() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Delivery channel unavailable");
        }
        if (request.url() != null && !webhooks.accepts(request.url())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected an approved HTTPS URL");
        }
        job.setUrl(request.url());
        if (request.priority() != null) {
            job.setPriority(request.priority());
        }
        if (request.dependsOnId() != null) {
            if (repository.findByIdAndOwnerName(request.dependsOnId(), owner())
                    .filter(parent -> parent.cadence() == Job.Cadence.ONCE).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dependsOnId does not exist");
            }
            job.setDependsOnId(request.dependsOnId());
        }
        repository.lockQuota(owner());
        if (repository.countByOwnerNameAndStatusIn(owner(), List.of(JobStatus.PENDING, JobStatus.RUNNING)) >= 100) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Active job limit reached");
        }
        job = repository.save(job);
        return toResponse(job);
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public JobResponse cancel(@PathVariable Long id) {
        // Serialize cancellation with the worker's claim.
        Job job = repository.findLockedByIdAndOwnerName(id, owner())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));
        if (!job.canMoveTo(JobStatus.CANCELLED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only pending jobs can be cancelled");
        }
        job.moveTo(JobStatus.CANCELLED);
        return toResponse(job);
    }

    @GetMapping
    public List<JobResponse> list() {
        return repository.findTop50ByOwnerNameOrderByIdDesc(owner()).stream().map(this::toResponse).toList();
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable Long id) {
        Job job = repository.findByIdAndOwnerName(id, owner())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));
        return toResponse(job);
    }

    private JobResponse toResponse(Job job) {
        return new JobResponse(job.getId(), job.getName(), job.getPriority(), job.getStatus(),
                job.getAttempts(), job.getDependsOnId(), job.getRunAt(),
                job.getLastResult(), job.getLastAttemptAt(), job.cadence(), job.channel());
    }
}
