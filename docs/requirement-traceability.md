# Assessment requirement traceability

This table maps the submitted assessment to implemented prototype behavior. “Implemented” means exercised by code or tests. It does not imply production readiness.

| Requirement | Implementation | Verification and boundary |
| --- | --- | --- |
| Requirement understanding and ambiguity | Requirement stage, structured clarification state and UI response | Workflow and browser tests. Replay detects only configured example phrases |
| Actionable task decomposition and dependencies | Ten-stage enum graph with validated mandatory edges and optional test/documentation edge | Cycle, dependency and integration tests. The graph schema is fixed; the model does not author or activate arbitrary DAGs |
| Brownfield repository reasoning | Bounded Java filename inventory in the repository stage | Live inventory is available to configured provider. Replay text is illustrative. No semantic indexing or diff analysis |
| Sequential, parallel and synchronized paths | Independent repository/risk and implementation/test/documentation tasks with validation join | Workflow graph tests and dashboard |
| Stateful execution and context | PostgreSQL workflow/task/edge/history/plan records; H2 file for local walkthrough | PostgreSQL integration and file-restart tests |
| Governance and human approvals | Separate engineer/reviewer roles, Java policy, expiring digest-bound architecture and summary reviews | HTTP security, stale/expired and concurrency tests. Local HTTP Basic needs TLS and external identity for deployment |
| Dynamic replanning | Versioned graph edits, dependency impact, selective reuse, stale review fencing | PostgreSQL brownfield scenario |
| Rollback and failure recovery | Draft plan rollback, bounded persistent retries, attempt fences and safe stop | Recovery and restart tests. It does not reverse code, schemas or deployments |
| Production code and API/schema generation | URL APIs, migrations, Compose and API-driven drafts | URL and infrastructure tests. Orchestration proposals are not applied as source changes |
| Unit, integration and regression testing | JUnit, Testcontainers, dashboard Playwright and CI thresholds | Forty-four Java tests plus browser workflow; CI fails on skipped infrastructure suites |
| Security, audit and traceability | Roles, policy decisions, versioned history, reviewer/reason/time, SHA-256 approval scope | HTTP authorization and audit tests. Database audit rows are not tamper-proof against administrators |
| Reliability metrics | Workflow totals, approval rate, closure time, retry and rollback counts | Dashboard API and UI. MTTR and end-to-end latency histograms are not currently implemented |
| Greenfield, brownfield and ambiguous scenarios | PostgreSQL-backed orchestrator integration tests | Greenfield exercises two gates; brownfield revises and rolls back; ambiguous pauses until clarification |
| Monitoring dashboard and demo | React, TypeScript, React Flow and local REST polling | Chrome engineer/reviewer flow with responsive screenshots |
| Deployment and release readiness | Docker Compose application stack; CI builds images | Kubernetes, production promotion, release artifacts and branch-protection rules are not implemented |

## Evidence files

* [Scenario and test map](testing-strategy.md)
* [Orchestration replay](evidence/workflow-replay.md)
* [PostgreSQL plan recovery](evidence/plan-recovery.md)
* [Desktop dashboard](evidence/dashboard-desktop.png)
* [Mobile dashboard](evidence/dashboard-mobile.png)
* [Governance instructions](governance.md)
* [Known boundaries](limitations.md)
