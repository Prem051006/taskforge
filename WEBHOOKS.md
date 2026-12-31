# TaskForge webhook delivery

Keep the app private until deployment safeguards are in place.
With no configured hosts, TaskForge rejects webhook submissions. In the
PowerShell session where your database settings are already available,
replace the example host with a receiver you control before starting the app.

```powershell
$env:TASKFORGE_WEBHOOK_HOSTS = 'hooks.example.com'
.\mvnw.cmd spring-boot:run
```

Use comma-separated exact hostnames. Choose a dedicated receiver because
all paths on an approved host are eligible. Use HTTPS on port 443 with
public IPv4 connectivity. Redirects are disabled. URLs are stored in the
database in plaintext, so keep credentials and tokens out of them.

Open http://localhost:8080/ and create an account. The local HTML file
only previews sample jobs. Jobs created before accounts existed remain
unassigned and hidden from users. Workers can still process them.

Submit a job from your signed-in dashboard or sign in with PowerShell
using your existing account. The CSRF token changes after login.

```powershell
$base = 'http://localhost:8080'
$credentials = Get-Credential -Message 'TaskForge account'
$session = Invoke-RestMethod "$base/session" -SessionVariable browser
Invoke-RestMethod "$base/login" -Method Post -WebSession $browser -Headers @{
    'X-CSRF-TOKEN' = $session.csrf
} -Body @{
    username = $credentials.UserName
    password = $credentials.GetNetworkCredential().Password
}
$session = Invoke-RestMethod "$base/session" -WebSession $browser
$body = @{
    name = 'Reminder'
    url = 'https://hooks.example.com/events'
    runAt = [DateTime]::UtcNow.AddMinutes(2).ToString('o')
} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$base/jobs" -WebSession $browser -Headers @{
    'X-CSRF-TOKEN' = $session.csrf
} -ContentType application/json -Body $body
```

For job 42 the receiver gets a JSON POST containing `{"jobId":42}` and
the header `Idempotency-Key: taskforge-42`. Store that key to avoid
repeating work if a response is lost. Return a 2xx status to acknowledge
delivery. Other statuses and network errors consume one of three attempts.
The worker retries on subsequent polls. The connect timeout is 3 seconds
and the call timeout is 10 seconds. The dashboard displays the latest
outcome and timestamp. Jobs without a URL complete without sending anything.

## Calling TaskForge from another application

Sign in, choose **API key**, then **Generate key**. Save the displayed
value in a secret manager. Generating another key replaces the previous
one. Choose **Revoke key** to stop future requests with that key.

Use the header `Authorization: Bearer <key>` on requests to
`GET /api/jobs`, `POST /api/jobs`, `GET /api/jobs/{id}` and
`POST /api/jobs/{id}/cancel`. These routes use the dashboard's JSON
format and ignore browser sessions. Use HTTPS outside local development.

With PowerShell 7, list your jobs without typing the secret into history.

```powershell
$token = Read-Host 'TaskForge key' -AsSecureString
Invoke-RestMethod http://localhost:8080/api/jobs -Authentication Bearer -Token $token -AllowUnencryptedAuthentication
```

Use that HTTP exception only on loopback. Accounts can have 100 pending
and running jobs combined. Dashboard polling and API requests share
120 job requests per minute per account. Login and registration share
10 attempts per minute per source IP. Request counters reset each clock
minute and on restart, and are local to each server. Account for proxy
addresses and multiple replicas before public deployment.
On HTTP 429, wait for Retry-After if present. For a full queue, wait for
completion or cancel pending work before submitting again.

## API reference

Use the bearer header above for every route below.

| Method | Route | Result |
| --- | --- | --- |
| POST | /api/jobs | 201 with the new job |
| GET | /api/jobs | Latest 50 owned jobs, newest first |
| GET | /api/jobs/{id} | One owned job |
| GET | /api/jobs/{id}/runs | Latest 50 recorded attempts, newest first |
| GET | /api/jobs/channels | Available delivery channels |
| POST | /api/jobs/{id}/cancel | Cancels a pending job, including future repeats |

```json
{
  "name": "Weekly report",
  "priority": "HIGH",
  "runAt": "2030-01-15T09:00:00+05:30",
  "cadence": "WEEKLY",
  "channel": "WEBHOOK",
  "url": "https://hooks.example.com/events"
}
```

Only name is required (1–255 characters). Priority defaults to NORMAL and
also accepts LOW and HIGH. Omit runAt to start immediately. Optional
dependsOnId must identify your own one-time job. A failed or cancelled
prerequisite leaves the dependent job pending until you cancel it.

Cadence defaults to ONCE. DAILY, WEEKLY and MONTHLY advance from the UTC
anchor after success, skipping missed intervals. A January 31 schedule
uses the last day of February and returns to March 31. The job ID stays
the same. Recurring delivery keys append the scheduled Unix second.
Three failures stop the series. History starts with migration V2.

Invalid input returns 400, missing or invalid keys 401, inaccessible
jobs 404, non-pending cancellation 409 and quota exhaustion 429.

## Owner notifications

Register and verify control of the intended dashboard username before
setting NOTIFY_OWNER to that exact username in Render. Store all provider
credentials in Render environment settings only. Never include them in a
job URL. A configured account's API key can trigger its notifications.

* TELEGRAM needs TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID. Start a chat
  with your bot first. Telegram may deliver duplicates after timeouts.
* EMAIL needs RESEND_API_KEY, NOTIFY_FROM (verified sender) and NOTIFY_TO.
  Resend receives the delivery key for retries.

Set channel to TELEGRAM or EMAIL and omit url. The job name is the message.
The recipient is fixed by the operator. Provider HTTP success indicates
acceptance, not that someone read the notification. Use non-sensitive names.
