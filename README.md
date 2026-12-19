# agentic-url-shortener
Java 21 multi-module project. See the [architecture](docs/architecture.md) for the planned platform.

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
