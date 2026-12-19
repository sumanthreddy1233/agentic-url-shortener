# Workflow replay verification

The packaged orchestrator JAR ran on loopback with the default file-backed H2 database in an isolated working directory. The HTTP client submitted “Make links enterprise ready” and polled the workflow endpoint. Version 1 reached WAITING_FOR_CLARIFICATION with four history entries.

After the answer “Return 410 on expiration”, the scheduler advanced version 2 to WAITING_FOR_APPROVAL with 27 history entries. The client asserted that all ten current tasks succeeded. The README includes an equivalent manual walkthrough.

RestartTest separately closed the application context after persisting the first result, reopened the file database and checked that the next claim received that result. WorkflowTest covers parallel claims, synchronization, cycle rejection, clarification, stale attempts and uncertain live leases.

These checks used replay fixtures. They do not establish model quality, PostgreSQL behavior, authenticated review, patch application or release readiness.
