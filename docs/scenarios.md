# Assessment scenarios and evidence

The automated scenarios run through the orchestrator and PostgreSQL in Testcontainers. They use a labelled deterministic replay provider. It does not call a model, inspect or change the repository, compile generated artifacts, or deploy anything. Save CI reports and replay screenshots with a demonstration.

| Input | Expected execution | Evidence required |
| --- | --- | --- |
| Create a shortener with click counts | URL API integration tests create, redirect and count duplicate-safe Kafka events | Test reports, PostgreSQL link row, 302 and analytics aggregate |
| Add expiry to the resolver and require 410 on a warm cache | Redis integration test checks expiry at the boundary on warm and cold reads. Replay replan changes the test dependency and invalidates downstream work | Test reports and [plan recovery evidence](evidence/plan-recovery.md) |
| Make links enterprise ready | Requirement fixture pauses for clarification. The dashboard test answers it, signs in as reviewer and records both approval gates | [Chrome screenshots](evidence/dashboard-desktop.png) and Playwright scenario |
| Revise and restore a workflow draft | PostgreSQL-backed replay revises a dependency, rejects a stale review and restores the earlier graph in a new version | [Plan recovery evidence](evidence/plan-recovery.md) |
| Restart during execution and exhaust retries | H2 file restart test preserves a retry deadline. Recovery unit tests check bounded attempts, cancellation and stale results | Surefire report and recovery tests |

The requirements about isolated source patching, generated-test execution, merge and release do not run in this prototype. See [requirement traceability](requirement-traceability.md) for exact boundaries.
