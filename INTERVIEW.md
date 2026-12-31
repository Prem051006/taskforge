# Explaining TaskForge

## A short walkthrough

I built a Spring Boot scheduler that stores jobs in PostgreSQL. A worker
claims one due job, commits the claim, and makes an HTTP request. A second
transaction records the outcome. If a worker crashes, a timer finds expired
claims and charges a failed attempt. I deployed the application on Render
and used Supabase for persistent storage.

## Follow a job in the source

1. AccountController handles session authentication. ApiKeys checks bearer
   keys for API calls. RequestLimits counts requests on this server.
2. JobController checks ownership, dependency and quota. Its PostgreSQL
   advisory lock prevents two simultaneous submissions exceeding the cap.
3. JobRepository orders eligible jobs by priority and ID. SKIP LOCKED
   allows a second transaction to claim a different row without waiting.
4. JobClaimService commits the claim before JobWorker calls WebhookClient.
   Job models legal transitions, retry counts and calendar arithmetic.
5. JobRecovery scans every ten seconds for claims older than sixty seconds.
   A late result from another worker cannot overwrite a newer claim.

## Practice questions

* Why can the same webhook arrive twice? The receiver can finish before
  the worker commits success. A retry can repeat that external effect.
  A receiver should persist the delivery key alongside its business change.
* What does the concurrency test prove? It checks for missing and duplicate
  claims in one database under parallel workers. It does not measure
  sustained production throughput, latency or HTTP delivery guarantees.
* What would you improve first? Use always-on hosting, shared request
  counters, retry backoff, bounded history retention and failure alerts.
* What happens during downtime? Pending rows survive. Once the worker
  returns, overdue repeats run once before advancing to the next future slot.

## Resume bullet

Built and deployed a Java and PostgreSQL job scheduler with transactional
job claiming, crash recovery, recurring schedules, authenticated REST APIs,
Flyway migrations and browser-based integration tests in GitHub Actions.
