# Known limitations and next production steps

This is an assessment prototype. It demonstrates the workflow engine, controls, URL application and evidence in a local environment.

| Area | Current behavior | Next production work |
| --- | --- | --- |
| Model use | Optional OpenAI adapter and deterministic replay. Runtime credentials and model calls are separate from a ChatGPT subscription | Provider evaluation, data handling approval, prompt evaluation and budget controls |
| Source changes | Agents produce bounded drafts. No repository write or build-runner tool is connected | Disposable worktrees, restricted runner, patch validation and independent build evidence |
| Plans | Ten fixed stages. Engineers can add one supported dependency for tests or docs | Typed planner proposals, schema validation, policy gate and graph compatibility tests |
| Approval | Local engineer and reviewer accounts with HTTP Basic | Enterprise identity provider, TLS, managed credentials and stronger reviewer identity |
| Audit | PostgreSQL history retains decisions and artifact digest scope | Append-only external archive, retention, tamper detection and access review |
| Metrics | Current counts and means derive from local history | Time-series latency, approval wait, recovery time, denominator windows and alert thresholds |
| Recovery | Draft rollback, retry, cancellation and lease fencing | Tool-side idempotency receipts, compensation for applied work and recovery drills |
| URL service | PostgreSQL, Redis and Kafka run in a local single-node Compose topology | Load testing, broker replication, database failover, retention, quotas and operational alerts |
| Dashboard | REST polling every 2.5 seconds | Streaming updates, external hosting, accessibility audit and session management |
| Deployment | Compose and locally built images | Kubernetes resource policy, secrets, network policy, rollout/rollback and release approval |

Live model quality, generated source quality, production security certification and deployment behavior have not been established by replay tests.
