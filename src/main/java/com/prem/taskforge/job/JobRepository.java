package com.prem.taskforge.job;

import org.springframework.data.jpa.repository.JpaRepository;

// Spring writes the save and find code for us
public interface JobRepository extends JpaRepository<Job, Long> {
}