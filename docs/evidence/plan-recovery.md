# Plan recovery verification

On 2026-12-19 the packaged Java 21 orchestrator ran on loopback against a temporary PostgreSQL 16 container. Flyway created the orchestration schema. The worker used replay fixtures. HTTP Basic authenticated the two local roles. The review actions below were submitted by the verification client with test credentials. They demonstrate authorization behavior only.

| Version | Operation | Observed result |
| --- | --- | --- |
| 1 | Submit “Support link expiration”, approve architecture and retain the pending summary request | Worker stopped for summary review |
| 2 | Revise TESTS with “Check warm cache” and add IMPLEMENTATION as a dependency | Seven task outputs reused. Architecture review required again |
| 2 | Attempt the pending version 1 approval | HTTP 409. The pending version 2 review remained available |
| 2 | Approve architecture | Revised tasks ran and produced a new summary request |
| 3 | Roll back to version 1 | Original graph restored as a new version. Architecture and summary each required a new decision |
| 3 | Approve both review requests in order | DRAFT_APPROVED |

See [the walkthrough](../failure-recovery.md) for equivalent requests. RecoveryTest checks task reuse, restored edges, retry exhaustion, concurrent cancellation and stale results. RestartTest closes and reopens H2 to check the stored retry deadline and attempt number. ReviewHttpTest exercises the actual embedded HTTP server to check stale decision status codes.

No live inference, source write, deployment or production rollback was performed. The temporary process and database were removed after verification.
