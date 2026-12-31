package com.prem.taskforge.job;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// Spring writes the save and find code for us
public interface JobRepository extends JpaRepository<Job, Long> {
    interface Run {
        Instant getFinished();
        boolean getSuccess();
        String getResult();
    }

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "insert into job_runs(job_id,success,result) values (:id,:ok,:message)", nativeQuery = true)
    void recordRun(Long id, boolean ok, String message);

    @Query(value = """
            select r.finished_at as finished, r.success, r.result from job_runs r
            join jobs j on j.id = r.job_id where j.owner_name = :owner and j.id = :id
            order by r.id desc limit 50
            """, nativeQuery = true)
    List<Run> history(Long id, String owner);
    // Serialize concurrent submissions for the same account until commit.
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtext(:owner))", nativeQuery = true)
    int lockQuota(@Param("owner") String owner);

    long countByOwnerNameAndStatusIn(String ownerName, List<JobStatus> statuses);

    // Next job to run: PENDING and not waiting on another job.
    // HIGH first, then NORMAL, then LOW; oldest first within a priority.
    @Query(value = """
            SELECT * FROM jobs j
            WHERE j.status = 'PENDING'
              AND (j.run_at IS NULL OR j.run_at <= CURRENT_TIMESTAMP)
              AND (j.depends_on_id IS NULL OR EXISTS (
                    SELECT 1 FROM jobs d
                    WHERE d.id = j.depends_on_id AND d.status = 'SUCCEEDED'))
            ORDER BY CASE j.priority
                         WHEN 'HIGH' THEN 0
                         WHEN 'NORMAL' THEN 1
                         ELSE 2
                     END,
                     j.id
            LIMIT 1
            FOR UPDATE OF j SKIP LOCKED
            """, nativeQuery = true)
    Optional<Job> findNextPending();

    // Lock one job while we change its status
    @Query(value = "SELECT * FROM jobs WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Job> findByIdForUpdate(@Param("id") Long id);

    // RUNNING jobs that started too long ago: their worker probably died
    @Query(value = """
            SELECT * FROM jobs
            WHERE status = 'RUNNING' AND started_at < :cutoff
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<Job> findStuck(@Param("cutoff") Instant cutoff);

    // Latest jobs for the dashboard
    List<Job> findTop50ByOwnerNameOrderByIdDesc(String ownerName);
    Optional<Job> findByIdAndOwnerName(Long id, String ownerName);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<Job> findLockedByIdAndOwnerName(Long id, String ownerName);
}
