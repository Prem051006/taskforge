# TaskForge

Schedule HTTPS webhooks from a browser or a REST client. Each account has a
private job queue. PostgreSQL handles job claiming with SKIP LOCKED.
Workers poll every two seconds and retry up to three total attempts.
Receivers should deduplicate deliveries using the idempotency key.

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
