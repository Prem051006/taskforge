# TaskForge

[Open the live preview](https://taskforge-y1kh.onrender.com) · [API guide](WEBHOOKS.md) · [Interview notes](INTERVIEW.md)

Schedule HTTPS webhooks from a browser or a REST client. Each account has a
private job queue. PostgreSQL handles job claiming with SKIP LOCKED.
Workers poll every two seconds and retry up to three total attempts.
Receivers should deduplicate deliveries using the idempotency key.

![TaskForge dashboard with a weekly job and a completed webhook](docs/dashboard.png)

## Architecture

### Ask Forge

Choose **Ask Forge** on the dashboard. Try “What went wrong?”, “Show job #3”
or “Remind me to study tomorrow at 6 am via Telegram”. Review the time,
delivery and repeat settings before choosing **Create job**. Without a
channel the draft starts in test mode. Dates use your browser's time zone.

The assistant uses a small local text classifier (weighted word similarity)
and explicit time rules. It reads the latest 50 loaded jobs and supports
relative minutes, hours and days, today or tomorrow, and daily, weekly or
monthly repeats. It cannot execute changes or answer general chat questions.
No model key or external prompt service is required.

Run its tests with `node --test src/test/js/assistant.test.cjs`.

### Request flow

```mermaid
flowchart LR
    B[Browser] -->|Session + CSRF| S[Spring Security]
    A[API client] -->|Bearer key| S
    S --> C[Job controller]
    C --> D[(PostgreSQL)]
    W[Scheduled worker] -->|Claim and commit| D
    W -->|HTTPS| R[Webhook / Telegram / Resend]
    W -->|Record result| D
    T[Recovery timer] -->|Expired claims| D
```

```mermaid
erDiagram
    TASKFORGE_ACCOUNTS ||--o{ JOBS : owns
    JOBS ||--o{ JOB_RUNS : records
    JOBS o|--o{ JOBS : prerequisite
    TASKFORGE_ACCOUNTS {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar api_digest UK
    }
    JOBS {
        bigint id PK
        varchar owner_name
        varchar status
        varchar cadence
        timestamptz run_at
        bigint depends_on_id
    }
    JOB_RUNS {
        bigint id PK
        bigint job_id FK
        boolean success
        timestamptz finished_at
        varchar result
    }
```

Ownership and dependencies are application-level relationships. The database
enforces the job history foreign key. The hosted service uses the isolated
taskforge_app schema via SPRING_FLYWAY_DEFAULTSCHEMA, SPRING_FLYWAY_SCHEMAS
and SPRING_DATASOURCE_HIKARI_SCHEMA. Preserve these settings on redeploy.

## Run locally

Use Java 17 or newer and PostgreSQL. Set DB_URL (a JDBC PostgreSQL URL),
DB_USERNAME and DB_PASSWORD in your environment. Never commit credentials.
Start with an empty database for development.

    .\mvnw.cmd spring-boot:run

Open http://localhost:8080 and register. [Webhook and API setup](WEBHOOKS.md)
explains the exact-host allowlist and API keys. Directly opening the HTML
file displays simulated data.

## Verify

    .\mvnw.cmd test
    .\mvnw.cmd '-Dtest=*Test,*Tests,DashboardIT' verify

The second command requires Chrome. Tests use temporary PostgreSQL.
DashboardIT runs a loopback web server and receiver. ExternalIT is excluded
from both commands and posts a synthetic ID to a public echo service only
when explicitly selected.

## Deploy

The Dockerfile runs the Java 17 application as a non-root user. The Render
Blueprint uses the free plan for evaluation. Sleeping instances delay jobs.
Use always-on compute before promising delivery times. Session state and
rate limits currently assume a single instance.

1. Use a dedicated Supabase database or isolated schema. Keep application
   tables outside exposed Data API schemas or disable Data API access.
   Use the session pooler JDBC URL with TLS and configure DB_USERNAME and
   DB_PASSWORD as Render secrets. Set TASKFORGE_WEBHOOK_HOSTS only for
   approved receiver domains.
2. Fresh schemas migrate on startup. For an existing Hibernate database,
   back up and inspect the tables first. Rehearse on a restored copy.
   Only for a compatible schema without Flyway history, set
   SPRING_FLYWAY_BASELINE_ON_MIGRATE=true for one startup. Baseline 0
   allows V1 to run. Remove that override after migration. Existing
   jobs without an owner stay hidden but are eligible for execution.
3. Deploy render.yaml and check /actuator/health for UP. Check Render logs
   for migration success and job outcomes. Test login, schedule a job and
   verify the receiver before inviting users.
