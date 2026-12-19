# Workflow execution contract

## From request to evidence

The requirement agent records acceptance criteria and unanswered questions. Material ambiguity suspends planning until a human supplies the missing decision. Repository analysis binds impacted files, APIs and dependencies to a Git revision. Architecture review records risks and alternatives. The planner proposes typed tasks with prerequisites, input references, output types and tool names.

```mermaid
flowchart TD
  Request --> Normalize
  Normalize --> Impact
  Normalize --> Risk
  Impact --> Design
  Risk --> Design
  Design --> Review{Design approved}
  Review -->|yes| Plan
  Review -->|no| Hold
  Plan --> Patch
  Plan --> TestDesign
  Plan --> Docs
  Patch --> Build
  TestDesign --> Build
  Build --> Quality
  Docs --> Quality
  Quality --> Summary
  Summary --> Release{Release approval}
```

The implementation agent proposes a diff in a workflow-owned worktree. Test design can proceed independently against accepted contracts. Integrate changes at a single revision before running the build. The testing agent interprets runner evidence. Documentation must match the integrated revision. Release readiness includes rationale, assumptions, unresolved risks, artifact digests, verification outcomes and limitations. Human approval authorizes only the reviewed release artifact.

## Scheduling and persistence

1. Reject unknown dependencies, duplicate IDs, cycles, unsupported tools and missing mandatory gates. Compute graph reachability before activating a plan.
2. Persist immutable requirement and plan versions. A workflow points to one active version. Store tasks, dependency edges, execution attempts and artifact references separately.
3. In a short transaction lock an eligible task, verify the active version, successful prerequisites, input digests, policy and approvals, then issue a lease and increasing fencing token. Record the attempt, audit event and outbox row atomically.
4. Execute outside the transaction. Limit concurrency to four tasks initially. Serialize writes to overlapping paths. Use an operation ID stable across retries for side effects.
5. Accept results only for the active version and current lease token. Verify expected outputs and actual tool exit status before committing success. A join requires every mandatory predecessor to pass.
6. On restart reconcile expired leases against operation receipts and workspace state. Pause uncertain external outcomes for review. Preserve pending approvals and completed tasks.

## Policy and revisions

Require authenticated human approval for public contract changes, migrations, security changes, merges and release promotion. Bind each decision to actor, action, workflow, task, plan revision, artifact digest, policy version and expiry. Recheck authorization immediately before execution. Agents cannot grant approvals. Deny destructive production operations.

On changed inputs freeze new claims, compare acceptance criteria and artifact digests, and traverse downstream edges. Fence superseded attempts. Carry forward only verified outputs with matching inputs and relevant context. Record the reason and affected nodes, validate the replacement DAG and atomically advance the active version. Require fresh approvals for the new plan. Retain old decisions for audit.

## Recovery

Allow three transient retries with backoff, two repair attempts and three plan revisions. Bound each tool call to 120 seconds and automated runtime to 15 minutes excluding human waits. Persist budgets across restarts. Never retry policy denial as a transient fault.

On exhaustion stop scheduling, reconcile in-flight work and compensate completed side effects in reverse dependency order. Discard only workflow-owned changes after preserving evidence. A failed compensation or irreversible migration requires human intervention. Report residual effects explicitly.

## Evidence

Record actor, correlation ID, plan, task, attempt, policy decision, prompt and model version, artifact digests, timestamps and state transitions. Redact secrets. Store concise decision summaries. Separate live and replay results.

Measure success across terminal runs, retry frequency across attempted tasks, rollback frequency across started runs, mean time from incident detection to verified recovery, and submission-to-terminal latency including approval wait. Report unresolved incidents separately. Keep workflow IDs in logs and traces to limit metric cardinality.
