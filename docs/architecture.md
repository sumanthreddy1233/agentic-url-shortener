# Agentic SDLC platform

This document describes the approved design. The initial build supplies three Spring Boot entry points and context tests. Feature commits and execution evidence establish which capabilities are operational.

## Service boundaries

| Owner | Port | Data and responsibilities |
| --- | --- | --- |
| orchestrator-service | 8080 | Engineering requests, plans, attempts, approvals, artifact references and audit history in the orchestration schema |
| url-shortener-service | 8081 | Mapping creation, resolution and deactivation in the shortener schema, with Redis as a cache |
| analytics-service | 8082 | Kafka click consumption, deduplication and aggregate queries in the analytics schema |

```mermaid
flowchart LR
  Reviewer --> Dashboard --> Orchestrator
  Orchestrator --> WorkflowDB[(Workflow state)]
  Orchestrator --> AI[Spring AI]
  Orchestrator --> Runner[Isolated workspace and build runner]
  Runner --> Evidence[Diffs and test reports]
  Client --> URL[URL service]
  URL --> Redis
  URL --> Links[(Mappings)]
  URL --> Kafka --> Analytics --> Counts[(Click aggregates)]
```

The React dashboard reads snapshots over REST and subscribes to events over SSE. After reconnecting it fetches current state. The redirect path has no orchestration or inference dependency.

## Redirect contract

POST /api/v1/urls accepts an HTTP or HTTPS destination, optional custom alias and optional UTC expiration. Reserve service routes. Persist a unique short code, retry generated collisions within a budget and return 409 for a custom alias conflict.

GET /{shortCode} checks Redis then PostgreSQL on a miss or cache outage. Cache entries carry absolute expiry. Bound TTL by remaining lifetime and check expiry again before issuing a 302. Return 410 at or beyond expiry and 404 for unknown codes. Evict deactivated mappings and test concurrent cache fills against deactivation.

Click events have unique IDs. Insert a consumer receipt and update counts in one transaction before acknowledging. Duplicate delivery leaves counts unchanged. Asynchronous click publication can lose events during crashes. Measure drops and document the gap. Use a transactional outbox for workflow transitions and URL creation.

## Runtime boundaries

Use separate database roles and Flyway histories per schema. Compose runs the local stack. Kubernetes deployments use separate service accounts, health probes, resource limits and external secrets. Run generated builds in disposable containers without host credentials or Docker socket access. Restrict networking and use a preloaded dependency cache. Fail closed if isolation is unavailable.

See [orchestration](orchestration-design.md), [decisions](engineering-decisions.md) and [scenario checks](scenarios.md).
