# Relay dashboard

View the [desktop screenshot](evidence/dashboard-desktop.png) and [mobile screenshot](evidence/dashboard-mobile.png) captured from the Chrome replay test after rollback and final draft approval.

The [README](../README.md) covers startup. Run locally with Java 21, Node.js and npm. The dashboard uses React, TypeScript, React Flow and the Vite development or preview proxy. The application is intentionally bound to loopback. Keep port 8080 available for the orchestrator and 5173 for the dashboard. The URL shortener, analytics stack and Docker are optional for the dashboard walkthrough.

## Walkthrough

1. Sign in as Engineer. Choose **New workflow** and enter “Make links enterprise ready”. In replay mode, supply “Return 410 on expiration for cached links” when clarification is requested.
2. Open another tab as Reviewer. Select **Inbox** and the matching workflow. Inspect the stage outputs, dependency edges and review digest. Enter a reason, choose a decision and record it. Architecture approval lets drafting continue. Rejection stops the workflow.
3. At the summary gate, return to the engineer tab. In **Plans**, select Tests and request a warm cache check. Require implementation first, give a reason and create a revision. The graph marks reused drafts and the new version requires fresh review.
4. After architecture approval, expand Tests in the comparison to inspect both outputs and prerequisites. To undo the revision, enter a rollback reason and restore the earlier draft. Inspect **Activity** and **Reviews** for the prior decisions and newly required gates.
5. Approve both stages to reach Draft approved. The workflow produces proposals only. The dashboard does not apply patches, run generated tests or promote releases.

## Freshness and metrics

The dashboard polls the workflow index and the selected workflow snapshot every 2.5 seconds after the previous poll completes. A workflow lock keeps the review digest and draft consistent. The server revalidates approval scope on submission. A stale decision returns 409. Network errors disable writes until a successful refresh. There is no SSE connection in this version.

Counts cover the local database. Closed workflows have the current state DRAFT_APPROVED, SAFE_STOPPED or FAILED. Draft approval rate is the approved share of these workflows. Mean time to close measures creation through last event for closed runs, including human waits. Retry counts include subsequent claims of a stage within a version. Rollbacks count recorded rollback revisions. Recovery time is not reported separately.

Session credentials stay in tab memory. Reload or sign out to discard the session. Basic authentication here is for local evaluation only. Do not expose the proxy or orchestrator publicly.

## Browser verification

Package the orchestrator with Maven and stop any existing listeners on ports 5173 and 8080 before testing. From the dashboard directory run the following commands with Chrome installed. Set PW_CHANNEL to msedge to use Microsoft Edge instead.

```powershell
npm.cmd ci
npm.cmd run build
npm.cmd run test:e2e
```

Playwright launches the preview server and a replay orchestrator using an in-memory H2 database. It drives separate browser contexts for the two roles, checks the stage inspector and version history, and tests resizing to 390 pixels. Screenshots are written to the ignored .local directory at the repository root. The browser test uses test decisions and no live model calls.
