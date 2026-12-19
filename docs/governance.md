# Draft review policy

The orchestrator binds to loopback. Configure distinct local passwords for engineer and reviewer before launch. Use the README walkthrough in Windows PowerShell. On PowerShell 7, use -AllowUnencryptedAuthentication only for these loopback calls. Remote deployment requires TLS, individual identities and an external identity provider. This policy covers only orchestration endpoints.

| Action | Role | Outcome |
| --- | --- | --- |
| Submit or clarify requirements | Engineer | Schedule draft analysis |
| Inspect tasks, history and approvals | Engineer or reviewer | Read only |
| Approve architecture | Reviewer | Resume planning and draft generation |
| Approve summary | Reviewer | Mark DRAFT_APPROVED |
| Reject either gate | Reviewer | Halt in SAFE_STOPPED |
| Renew expired or superseded content | Engineer | Require another review |

POST requests use the X-Workflow-Request header with value 1 for the local API. Keep cross-origin access disabled. Credentials and the reviewer identity belong to the authentication layer. The request body contains only a digest and a decision reason.

## Inspect a pending decision

Use the workflow URL from the README. Run this inspection separately at each pause.

```powershell
$reviewer = Get-Credential -UserName reviewer -Message 'Review account'
$pending = (Invoke-RestMethod "$url/approvals" -Credential $reviewer) | Where-Object status -eq PENDING
$pending | Format-List
(Invoke-RestMethod $url -Credential $reviewer).tasks | Format-List stage,state,output
```

Check the stage, workflow, expiry and drafts. Submit a decision only when ready.

```powershell
$action = Read-Host 'Enter approve or reject'
if ($pending -and $action -in @('approve','reject')) {
    $body = @{ digest = $pending.digest; reason = (Read-Host 'Reason for this decision') } | ConvertTo-Json
    $endpoint = "http://localhost:8080/api/v1/approvals/$($pending.id)/$action"
    Invoke-RestMethod $endpoint -Method Post -Credential $reviewer -Headers $headers -ContentType application/json -Body $body
}
```

A request expires after 30 minutes. If the digest, version or policy changed, or the request expired, a decision returns 409. An engineer can POST to the workflow URL with /renew appended to replace a stale pending request. Inspect the replacement before acting. A decided request cannot be reused.

The workflow row lock serializes decisions with task updates. SHA-256 covers the policy version, workflow, provider, plan version, gate, requirement, answer and task snapshots including dependencies. The approval record retains the reviewer, reason and time. These local records are mutable by a database administrator.

Migration V2 safely stops older running or pending approval workflows that lack review records. Their history remains readable. Start a fresh request for the two-gate flow. Approval grants no repository, migration, merge or deployment authority.
