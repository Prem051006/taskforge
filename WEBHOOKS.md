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
