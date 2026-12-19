package dev.sdlc.orchestrator;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workflows")
class DashboardController {
    record Entry(UUID id, String requirement, String state, String provider, int version,
                 Instant createdAt, int retries, int rollbacks, Instant lastEvent) {}
    record Dashboard(String provider, List<Entry> workflows) {}
    record Snapshot(Workflow workflow, List<ReviewPolicy.Review> approvals, List<PlanRevisions.Plan> plans,
                    boolean reviewCurrent) {}

    private final WorkflowStore store;
    private final PlanRevisions plans;
    private final EngineeringAgents agents;
    private final JdbcClient db;

    DashboardController(WorkflowStore store, PlanRevisions plans, EngineeringAgents agents, JdbcClient db) {
        this.store = store;
        this.plans = plans;
        this.agents = agents;
        this.db = db;
    }

    @GetMapping
    Dashboard index() {
        var entries = db.sql("""
                SELECT w.id, w.requirement, w.state, w.provider, w.version, w.created_at,
                    (SELECT COUNT(*) FROM orchestration.history h
                        WHERE h.workflow_id=w.id AND h.action='CLAIMED' AND h.attempt>1) AS retries,
                    (SELECT COUNT(*) FROM orchestration.plan_revision p
                        WHERE p.workflow_id=w.id AND p.kind='ROLLBACK') AS rollbacks,
                    (SELECT MAX(recorded_at) FROM orchestration.history h WHERE h.workflow_id=w.id) AS last_event
                FROM orchestration.workflow w ORDER BY w.created_at DESC, w.id
                """).query((rs, n) -> new Entry(rs.getObject("id", UUID.class), rs.getString("requirement"),
                rs.getString("state"), rs.getString("provider"), rs.getInt("version"),
                rs.getTimestamp("created_at").toInstant(), rs.getInt("retries"), rs.getInt("rollbacks"),
                rs.getTimestamp("last_event").toInstant())).list();
        return new Dashboard(agents.provider(), entries);
    }

    // One workflow lock keeps the displayed draft and the approval digest on the same revision.
    @GetMapping("/{id}/snapshot")
    @Transactional
    public Snapshot snapshot(@PathVariable UUID id) {
        var workflow = store.read(id);
        var reviews = store.reviews(id);
        boolean current = reviews.stream().anyMatch(r -> r.status().equals("PENDING")
                && r.version() == workflow.version() && store.current(workflow, r));
        return new Snapshot(workflow, reviews, plans.plans(id), current);
    }
}
