package dev.sdlc.orchestrator;

import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class PlanRevisions {
    record Change(int expectedVersion, Stage stage, String instruction, String reason, boolean afterImplementation) {}
    record Rollback(int expectedVersion, int targetVersion, String reason) {}
    record Plan(int version, Integer sourceVersion, String kind, String actor, String reason,
                String requirement, String answer, Instant createdAt) {}

    private final WorkflowStore store;
    private final JdbcClient db;

    PlanRevisions(WorkflowStore store, JdbcClient db) {
        this.store = store;
        this.db = db;
    }

    List<Plan> plans(UUID id) {
        return db.sql("SELECT * FROM orchestration.plan_revision WHERE workflow_id=? ORDER BY version")
                .param(id).query((rs, n) -> new Plan(rs.getInt("version"), rs.getObject("source_version", Integer.class),
                        rs.getString("kind"), rs.getString("actor"), rs.getString("reason"),
                        rs.getString("requirement"), rs.getString("answer"), rs.getTimestamp("created_at").toInstant())).list();
    }

    @Transactional
    public Workflow replan(UUID id, Change change, String actor) {
        var workflow = check(id, change.expectedVersion(), change.reason());
        if (change.stage() == null || change.instruction() == null || change.instruction().isBlank()
                || change.instruction().length() > 4000 || (change.afterImplementation()
                && change.stage() != Stage.TESTS && change.stage() != Stage.DOCUMENTATION)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid stage, instruction or dependency");
        }
        return activate(workflow, plans(id).getLast(), change, actor, change.reason());
    }

    @Transactional
    public Workflow rollback(UUID id, Rollback request, String actor) {
        var workflow = check(id, request.expectedVersion(), request.reason());
        Plan source = plans(id).stream().filter(p -> p.version() == request.targetVersion()
                && p.version() < workflow.version()).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected an earlier plan"));
        return activate(workflow, source, null, actor, request.reason());
    }

    private Workflow check(UUID id, int expected, String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a change reason");
        }
        Workflow workflow = store.read(id); // Acquires the workflow lock until activation commits.
        if (workflow.version() != expected || workflow.state().equals("WAITING_FOR_CLARIFICATION")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Check active plan and pending clarification");
        }
        long changes = plans(id).stream().filter(p -> Set.of("REPLAN", "ROLLBACK").contains(p.kind())).count();
        if (changes >= 3) throw new ResponseStatusException(HttpStatus.CONFLICT, "Revision budget exhausted");
        return workflow;
    }

    private Workflow activate(Workflow current, Plan source, Change change, String actor, String reason) {
        UUID id = current.id();
        int next = current.version() + 1;
        String kind = change == null ? "ROLLBACK" : "REPLAN";
        boolean replace = change != null && change.stage() == Stage.REQUIREMENTS;
        var previous = store.tasks(id, source.version());
        var graph = Stage.validate(previous.stream().map(task -> {
            var dependencies = new ArrayList<>(task.requires());
            if (change != null && change.stage() == task.stage() && change.afterImplementation()
                    && !dependencies.contains(Stage.IMPLEMENTATION)) dependencies.add(Stage.IMPLEMENTATION);
            return new Stage.Node(task.stage(), dependencies);
        }).toList());

        // Incomplete work and all transitive consumers must be recomputed. Never copy a final sign-off.
        Set<Stage> dirty = EnumSet.of(Stage.SUMMARY);
        if (change != null) dirty.add(change.stage());
        for (var task : previous) {
            if (!task.state().equals("SUCCEEDED") || task.output() == null) dirty.add(task.stage());
        }
        int size;
        do {
            size = dirty.size();
            for (var node : graph) {
                if (!Collections.disjoint(dirty, node.requires())) dirty.add(node.stage());
            }
        } while (size != dirty.size());

        db.sql("UPDATE orchestration.review SET status='SUPERSEDED' WHERE workflow_id=? AND status='PENDING'")
                .param(id).update();
        db.sql("""
                UPDATE orchestration.task SET state='CANCELLED', lease_until=NULL, retry_at=NULL
                WHERE workflow_id=? AND version=? AND state IN ('PENDING','RUNNING')
                """).params(id, current.version()).update();
        db.sql("""
                UPDATE orchestration.workflow SET requirement=?, answer=?, version=?, state=? WHERE id=?
                """).params(replace ? change.instruction() : source.requirement(), replace ? null : source.answer(),
                        next, dirty.contains(Stage.ARCHITECTURE) ? "RUNNING" : "WAITING_FOR_APPROVAL", id).update();
        store.initialize(id, next, graph, kind, actor, reason, source.version());
        for (var task : previous) {
            boolean reuse = !dirty.contains(task.stage());
            String instruction = replace ? null : task.instruction();
            if (!replace && change != null && change.stage() == task.stage()) instruction = change.instruction();
            db.sql("""
                    UPDATE orchestration.task SET instruction=?, state=?, output_text=?, reused_from=?
                    WHERE workflow_id=? AND version=? AND stage=?
                    """).params(instruction, reuse ? "SUCCEEDED" : "PENDING", reuse ? task.output() : null,
                            reuse ? source.version() : null, id, next, task.stage().name()).update();
            store.record(id, next, task.stage(), 0, (reuse ? "REUSED " : "INVALIDATED ") + source.version());
        }
        if (!dirty.contains(Stage.ARCHITECTURE)) store.issue(store.read(id), Stage.ARCHITECTURE);
        return store.read(id);
    }
}
