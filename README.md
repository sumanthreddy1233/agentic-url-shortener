# agentic-url-shortener
Java 21 multi-module project. See the [architecture](docs/architecture.md) and [testing guide](docs/testing-strategy.md) for coverage, prerequisites and scenario commands.

[Build and verify](.github/workflows/ci.yml) checks pull requests and pushes to main. See [CI quality gates](docs/testing-strategy.md#ci-quality-gates) for coverage thresholds and local reproduction.

* [Assessment requirement traceability](docs/requirement-traceability.md)
* [Known limitations](docs/limitations.md)
* [Interview demonstration guide](docs/demo-guide.md)

## Open the dashboard

Build the services with `.\mvnw.cmd clean verify` from the repository root. For a local replay demo, start the orchestrator in PowerShell with two distinct passwords. The following example uses PowerShell 7.

```powershell
$env:ENGINEER_PASSWORD = Read-Host 'Engineer password' -MaskInput
$env:REVIEWER_PASSWORD = Read-Host 'Reviewer password' -MaskInput
$env:WORKFLOW_MODE = 'replay'
.\mvnw.cmd -pl orchestrator-service spring-boot:run
```

In a separate terminal with Node.js and npm installed, run the following from the repository root.

```powershell
Set-Location dashboard
npm.cmd ci
npm.cmd run dev
```

Open [Relay](http://127.0.0.1:5173) as Engineer and sign in as Reviewer in another tab. Start a workflow with “Make links enterprise ready”, then clarify the expiration rule. In the reviewer inbox inspect Architecture and record a decision. After approval inspect the summary, revise the test stage under Plans, or restore an earlier version. The Activity tab shows the execution history. See [the dashboard guide](docs/dashboard.md) for verification and limitations.

## Run an engineering workflow

From the repository root with JDK 21 and JAVA_HOME configured, set distinct ENGINEER_PASSWORD and REVIEWER_PASSWORD environment variables before running `.\mvnw.cmd -pl orchestrator-service spring-boot:run`. Both local accounts are disabled if either password is missing. Only health checks are public. The orchestrator uses HTTP Basic on loopback for this demo. Keep it local. See [review policy](docs/governance.md).

In a second PowerShell terminal submit an ambiguous requirement. Read the workflow until its state is WAITING_FOR_CLARIFICATION.

```powershell
$api = 'http://localhost:8080/api/v1/workflows'
$engineer = Get-Credential -UserName engineer -Message 'Engineer account'
$headers = @{ 'X-Workflow-Request' = '1' }
$request = @{ requirement = 'Make links enterprise ready' } | ConvertTo-Json
$flow = Invoke-RestMethod -Method Post -Uri $api -Credential $engineer -Headers $headers -ContentType application/json -Body $request
$url = "$api/$($flow.id)"
Invoke-RestMethod $url -Credential $engineer | ConvertTo-Json -Depth 8
```

Stop and restart the process in the same working directory to check persistence. Then supply the missing behavior.

```powershell
$answer = @{ answer = 'Return 410 at expiration even on a Redis hit' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$url/clarifications" -Credential $engineer -Headers $headers -ContentType application/json -Body $answer
Invoke-RestMethod "$url/graph" -Credential $engineer | Format-Table stage,state,attempt
(Invoke-RestMethod $url -Credential $engineer).history | Format-Table
```

The second plan pauses at WAITING_FOR_APPROVAL after architecture and again after summary. Follow the [review walkthrough](docs/governance.md) at each pause. Nothing is applied, compiled or promoted by the workflow. The default replay adapter uses deterministic URL creation and expiration examples. It does not perform live inference. See [replanning and draft rollback](docs/failure-recovery.md) to revise dependencies, inspect reused work and recover an earlier plan.

* Default storage is a local H2 file under the process working directory in `.local`. For PostgreSQL set WORKFLOW_DB_URL, WORKFLOW_DB_USER and WORKFLOW_DB_PASSWORD to a JDBC URL and a dedicated role owning the orchestration schema. Flyway initializes the tables.
* For live Spring AI inference set WORKFLOW_MODE to openai, WORKFLOW_MODEL to a compatible model and OPENAI_API_KEY in the process environment. This sends requirements, answers, upstream drafts and Java filename inventory to the provider and can incur charges. Use sanitized requests only. The worker resumes only workflows matching its provider and model.
* The worker runs up to four tasks per instance. Expired replay leases are reclaimed up to three total attempts. Uncertain live calls stop for review. A response must match the current plan, stage and attempt before its lease expires.

## Try the URL service

Set JAVA_HOME to a JDK 21 installation. From the repository root in PowerShell run

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd -pl url-shortener-service spring-boot:run
```

In a second terminal create a mapping and inspect its redirect without following it.

```powershell
$base = 'http://localhost:8081'
$body = @{ originalUrl = 'https://example.org/docs'; customAlias = 'guide' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$base/api/v1/urls" -ContentType application/json -Body $body
curl.exe -i "$base/guide"
Invoke-RestMethod "$base/api/v1/urls/guide"
Invoke-RestMethod -Method Delete -Uri "$base/api/v1/urls/guide"
curl.exe -i "$base/guide"
```

Expect a 302 with the original destination, then a 404 after deactivation. Metadata remains available with `active=false`. Existing aliases return 409 on creation, including deactivated aliases.

Omit `customAlias` for an eight-character Base62 code. Custom aliases are case-sensitive and accept 1–64 ASCII letters, digits, underscores or hyphens. The service reserves api, actuator and error. Optional `expiresAt` accepts a future ISO 8601 instant such as `2035-01-01T00:00:00Z`. At or after that instant redirects return 410. Invalid input returns 400.

The default profile uses process-local memory. Restarting clears all mappings. Management endpoints have no authentication yet. Run only in a trusted local environment.

## Run with PostgreSQL, Redis and Kafka

Stop the standalone URL service first. With Docker Compose and JDK 21 available, copy `.env.example` to `.env` once and fill in three distinct passwords. PostgreSQL reads these on first volume initialization. Keep them stable across restarts.

```powershell
.\mvnw.cmd clean verify
docker compose up --build -d
docker compose ps
```

Compose builds from the packaged service JARs and activates the `infra` profile. Wait for both health endpoints to report UP. Use a fresh alias for each run.

```powershell
Invoke-RestMethod http://localhost:8081/actuator/health
Invoke-RestMethod http://localhost:8082/actuator/health
$alias = 'demo-' + [guid]::NewGuid().ToString('N')
$body = @{ originalUrl = 'https://example.org'; customAlias = $alias } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/v1/urls -ContentType application/json -Body $body
curl.exe -i "http://localhost:8081/$alias"
Invoke-RestMethod "http://localhost:8082/api/v1/urls/$alias/analytics"
```

Expect a 302 and eventually one click. Repeat only the analytics query if the consumer is catching up. Codes without recorded clicks return zero, including unknown codes. Use `docker compose down` to stop while retaining database and broker volumes.

* Flyway manages separate shortener and analytics schemas. Mapping insertion and the creation outbox share a transaction. The relay publishes to `url.created.v1` with at-least-once delivery.
* Redis caches active links for up to five minutes with an absolute expiry check on every redirect. Cache misses use a shared row lock during population. A failed eviction rolls back deactivation and returns 503.
* Successful GET redirects enqueue best-effort `url.clicked.v1` events. Queue overflow and send failures increment `url.click.dropped`. A process crash can lose queued clicks. Receipts and counters commit together so repeated event IDs count once. Failed records go to `url.clicked.dlt.v1` after retries.
* This local setup uses a single broker and retains receipts indefinitely. Define retention and replay limits before production use. Testcontainers tests skip automatically when Docker is unavailable.
