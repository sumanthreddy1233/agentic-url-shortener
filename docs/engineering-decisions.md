# Engineering decisions

| Decision | Reason | Cost or review trigger |
| --- | --- | --- |
| Java 21 and Spring Boot with Spring AI | Typed model responses and tool adapters can share Java validation and testing | Pin the BOM and test provider contracts before upgrades |
| PostgreSQL-backed DAG scheduler | Durable joins, revision activation and gates can share transactional state | Own lease recovery and replay testing. Evaluate Temporal or Camunda before broad production adoption |
| Eight logical agents within one orchestrator | Share policy checks and context without distributed agent coordination | Isolate untrusted execution in a separate runner |
| Current state plus append-only history | Direct eligibility queries and traceable decisions | Audit retention and independent tamper resistance require additional controls |
| Kafka for event delivery | Analytics can recover independently of redirect processing | Consumers must tolerate duplicates and delayed delivery |
| Redis for disposable cache data | Reduce repeated mapping lookups | Test invalidation races and database fallback |
| Live and recorded model adapters | Repeatable CI with separately demonstrable live inference | Label replay and never use recorded tool results as proof of a live build |
