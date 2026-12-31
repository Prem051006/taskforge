ALTER TABLE jobs ADD COLUMN cadence varchar(16) NOT NULL DEFAULT 'ONCE',
    ADD COLUMN channel varchar(16) NOT NULL DEFAULT 'WEBHOOK',
    ADD COLUMN anchor_at timestamptz;
CREATE TABLE job_runs (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id bigint NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    finished_at timestamptz NOT NULL DEFAULT now(),
    success boolean NOT NULL,
    result varchar(255) NOT NULL
);
CREATE INDEX job_runs_recent ON job_runs(job_id, id DESC);
