package com.prem.taskforge.job;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Spring writes the save and find code for us
public interface JobRepository extends JpaRepository<Job, Long> {

    // Next job to run: PENDING only, HIGH first, then NORMAL, then LOW.
    // Within the same priority, the oldest job (smallest id) goes first.
    @Query(value = """
            SELECT * FROM jobs
            WHERE status = 'PENDING'
            ORDER BY CASE priority
                         WHEN 'HIGH' THEN 0
                         WHEN 'NORMAL' THEN 1
                         ELSE 2
                     END,
                     id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<Job> findNextPending();
}