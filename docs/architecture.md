# Agentic SDLC platform

This document describes the implemented prototype and its boundaries. The [requirement map](requirement-traceability.md) links assessment criteria to implementation and evidence.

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

The React dashboard polls REST snapshots every 2.5 seconds. It does not use SSE. The redirect path has no orchestration or inference dependency.

## Orchestration boundary

The orchestrator runs a fixed, validated dependency graph with ten named stages. Replay provides deterministic examples. Optional Spring AI calls draft structured artifacts but have no source-writing or shell tools. Java validates workflow state, retry budgets, revisions, policies and approval digests. A reviewed summary reaches DRAFT_APPROVED. This is draft approval, not a code merge or release.

PostgreSQL is supported and covered by Testcontainers. The local dashboard guide uses a separate H2 database. An optional OpenAI API key configures runtime inference. A ChatGPT subscription does not provide this API credential.

## Redirect contract

POST /api/v1/urls accepts an HTTP or HTTPS destination, optional custom alias and optional UTC expiration. Reserve service routes. Persist a unique short code, retry generated collisions within a budget and return 409 for a custom alias conflict.

GET /{shortCode} checks Redis then PostgreSQL on a miss or cache outage. Cache entries carry absolute expiry. Bound TTL by remaining lifetime and check expiry again before issuing a 302. Return 410 at or beyond expiry and 404 for unknown codes. Evict deactivated mappings and test concurrent cache fills against deactivation.

Click events have unique IDs. Insert a consumer receipt and update counts in one transaction before acknowledging. Duplicate delivery leaves counts unchanged. Asynchronous click publication can lose events during crashes. Measure drops and document the gap. Use a transactional outbox for workflow transitions and URL creation.

## Runtime boundaries

Use separate database roles and Flyway histories per schema. Compose runs the local stack. Kubernetes deployments use separate service accounts, health probes, resource limits and external secrets. Run generated builds in disposable containers without host credentials or Docker socket access. Restrict networking and use a preloaded dependency cache. Fail closed if isolation is unavailable.

See [orchestration](orchestration-design.md), [decisions](engineering-decisions.md), [governance](governance.md), [recovery](failure-recovery.md) and [scenarios](scenarios.md).
