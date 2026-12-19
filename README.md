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

This milestone uses process-local memory. Restarting clears all mappings. Management endpoints have no authentication yet. Run only in a trusted local environment.
