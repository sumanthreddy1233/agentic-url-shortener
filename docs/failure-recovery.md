# Replanning and draft recovery

Use the [README workflow](../README.md) to create a request. Approve architecture and let the worker reach summary review. Keep the pending summary ID for the stale approval check. Use an authenticated engineer for changes and a reviewer for decisions.

## Change the dependency graph

The following PowerShell example uses the workflow URL, credentials and headers from the README. Use a fresh workflow for this demonstration.

```powershell
$current = Invoke-RestMethod $url -Credential $engineer
$change = @{
    expectedVersion = $current.version
    stage = 'TESTS'
    instruction = 'Check expired links after priming Redis with the new implementation'
    reason = 'Tests must review the implementation draft before validation'
    afterImplementation = $true
} | ConvertTo-Json
$revised = Invoke-RestMethod "$url/replan" -Method Post -Headers $headers -Credential $engineer -ContentType application/json -Body $change
$revised.tasks | Format-Table stage,state,requires,reusedFrom
Invoke-RestMethod "$url/plans" -Credential $engineer | ConvertTo-Json -Depth 5
```

The TESTS node now depends on IMPLEMENTATION and PLAN. TESTS, VALIDATION and SUMMARY return to pending. Completed documentation and implementation drafts survive. The previous pending review is superseded. An attempt to approve it returns 409.

The new version pauses for architecture approval even when the design is reused. Follow the [review walkthrough](governance.md) to resume it. The final draft still needs a separate decision.

## Roll back to the previous draft

```powershell
$rollback = @{
    expectedVersion = $revised.version
    targetVersion = $current.version
    reason = 'Return to the earlier test plan'
} | ConvertTo-Json
$restored = Invoke-RestMethod "$url/rollback" -Method Post -Headers $headers -Credential $engineer -ContentType application/json -Body $rollback
$restored.tasks | Format-Table stage,state,requires,reusedFrom
Invoke-RestMethod "$url/plans/$($revised.version)/graph" -Credential $engineer | Format-Table stage,state
```

Rollback copies the selected dependency graph and eligible successful outputs into a **new** version. It never transfers approval authority. The final summary is recomputed. No repository or deployment changes occur in this draft-only runtime. Historical drafts and decisions remain available.

## Safety rules

* An engineer identifies the changed stage. Java validates the proposed graph, computes downstream impact and activates the new plan under the workflow lock. Only TESTS and DOCUMENTATION allow adding the optional implementation dependency. Mandatory edges cannot be removed.
* Set stage to REQUIREMENTS to replace the overall requirement. This clears the clarification and all prior stage instructions, and invalidates every result. For a narrower correction, instruction replaces the prior scoped note for that stage. Replay displays the note alongside the fixture. Live inference receives the note in the claim.
* Existing workflows start with their active version as the V3 migration baseline. New versions retain requirement, clarification, source version, actor and reason. Up to three explicit replans and rollbacks combined are allowed per workflow. Stale expected versions and exhausted budgets return 409 without changing the active plan.
* A pending clarification must be answered first. Claims use version and attempt fences. Superseded workers may finish an external model request but cannot commit the result.
* Transient failures retry after 1, 2 and 4 seconds. Invalid output attempts retry after 1 and 2 seconds. The next eligible time and attempt are durable. Permanent failures and exhausted retries stop the workflow and cancel sibling claims. Replay leases can be reclaimed up to three total attempts. A lost live lease requires human investigation.
* No model fallback is selected automatically. Auto-switching to replay would produce misleading evidence. Retry records carry the failure category and no provider payload.
