# Testing the assessment

Use Java 21, the Maven wrapper and a running Docker engine with Linux containers. Run the full suite from the repository root.

```powershell
.\mvnw.cmd -B -ntp clean verify
Get-Content *-service/target/surefire-reports/*.txt | Select-String 'Tests run:'
```

Check skips as well as the exit status. Testcontainers suites automatically skip if Docker is unavailable. A build with skipped container tests does not verify the infrastructure. Docker pulls PostgreSQL 16, Redis 7 and Apache Kafka 3.9.1 as needed. The tests allocate their own databases and ports. There is no need to start Compose or provide model credentials.

## Coverage and evidence

| Check | Test class | Evidence |
| --- | --- | --- |
| Mandatory gates and approval scope | ReviewPolicyTest | Different stage, version, provider, instruction, dependencies or source version changes review scope |
| Concurrency and persistence | WorkflowTest, RestartTest, RecoveryTest | Fork and join ordering, lease fencing, durable retry deadline, bounded failures and graph revisions |
| Real HTTP error handling | ReviewHttpTest | The second use of a review returns 409 |
| Three assessment scenarios | WorkflowInfrastructureTest | HTTP authentication, scheduled worker, PostgreSQL migrations, history and competing decisions |
| URL behavior | LinkApiTest, LinkServiceTest, LinkCacheTest | Input validation, conflict, expiry boundary, TTL, cache failure and simultaneous alias claims |
| URL persistence and cache | LinkInfrastructureTest | Mapping, outbox drainage, eviction and rejection of expired warm and cold lookups |
| Event processing | AnalyticsInfrastructureTest | Duplicate suppression, out-of-order timestamps, dead-letter routing and progress after invalid input |

## Reproduce one scenario

```powershell
.\mvnw.cmd -pl orchestrator-service '-Dtest=WorkflowInfrastructureTest#brownfieldChangeSupersedesReviewAndRestoresEarlierPlan' test
```

The orchestrator cases use deterministic replay and test-only accounts. Greenfield checks both review gates before a draft is accepted. Brownfield revises the test dependency, reuses seven tasks, rejects a stale decision and restores the original graph. The ambiguous case checks that no approval exists before clarification, then rejects the architecture. Concurrent approval and rejection must produce one success and one conflict, whichever reaches the database first.

The Redis expiry case advances the resolver clock to the stored cutoff without waiting for the Redis key to expire. The Kafka failure case follows an invalid event with a valid event on the same partition. A dead-letter record and one counted click must both appear. Retries can generate expected error logs.

Inspect the XML and text reports under each module's target/surefire-reports directory. These tests validate service behavior and orchestration of draft work. They do not assess live model output, generated application compilation, or production deployment. The URL and analytics tests use separate brokers. For the cross-service redirect-to-click walkthrough, follow the Compose instructions in the README.

## CI quality gates

The GitHub Actions workflow runs on pull requests, pushes to main and manual dispatch. It uses an Ubuntu runner, Java 21, Node 24, Python 3 and Docker. The job runs the replay adapter and needs no model credentials. It builds local images without publishing or deploying them.

Maven generates per-service JaCoCo reports under `target/site/jacoco`. The separate report check requires at least 80% line and 60% branch coverage **in each service**. It rejects missing infrastructure suites, missing coverage, empty test reports, failed tests and skips. These are project thresholds. The assessment does not specify percentages.

To reproduce the checks from PowerShell, start Docker, set JAVA_HOME and use the local Compose configuration from the README. Leave ports 8080 and 5173 available for Playwright.

```powershell
docker compose config --quiet
python -m unittest discover -s ci
.\mvnw.cmd -B -ntp clean verify
python ci/verify_reports.py
docker compose build shortener analytics
Set-Location dashboard
npm.cmd ci
npm.cmd audit --audit-level=high
npm.cmd run format:check
npm.cmd run build
npx.cmd --no-install playwright install chromium
$env:PW_CHANNEL = 'chromium'
npm.cmd run test:e2e
```

The job summary lists test counts and coverage. The verification artifact retains available Surefire XML, JaCoCo reports and two replay screenshots for seven days. A failed build may only produce partial evidence. The job does not enable branch protection or authorize a release.
