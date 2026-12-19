package dev.sdlc.orchestrator;

import static dev.sdlc.orchestrator.Workflow.*;
import dev.sdlc.orchestrator.ReviewPolicy.Review;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class WorkflowStore {
    private final JdbcClient db;

    WorkflowStore(JdbcClient db) {
        this.db = db;
    }

    @Transactional
    public UUID create(String requirement, String provider) {
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO orchestration.workflow(id, created_at, requirement, state, provider, version) VALUES (?, CURRENT_TIMESTAMP, ?, 'RUNNING', ?, 1)")
                .params(id, requirement, provider).update();
        initialize(id, 1, Stage.graph(), "INITIAL", "engineer", "Submitted", null);
        return id;
    }

    void initialize(UUID id, int version, List<Stage.Node> graph, String kind, String actor, String reason, Integer source) {
        db.sql("""
                INSERT INTO orchestration.plan_revision(workflow_id, version, source_version, kind, actor, reason, requirement, answer)
                SELECT id, version, ?, ?, ?, ?, requirement, answer FROM orchestration.workflow WHERE id=? AND version=?
                """).params(source, kind, actor, reason, id, version).update();
        for (var node : graph) {
            db.sql("INSERT INTO orchestration.task(workflow_id, version, stage, state) VALUES (?, ?, ?, 'PENDING')")
                    .params(id, version, node.stage().name()).update();
        }
        for (var node : graph) {
            for (Stage dependency : node.requires()) {
                db.sql("INSERT INTO orchestration.edge VALUES (?, ?, ?, ?)")
                        .params(id, version, node.stage().name(), dependency.name()).update();
            }
        }
        record(id, version, null, 0, "PLAN_CREATED");
    }

    @Transactional
    public void clarify(UUID id, String answer) {
        var row = lock(id);
        if (!row.state.equals("WAITING_FOR_CLARIFICATION")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No clarification pending");
        }
        db.sql("UPDATE orchestration.workflow SET answer=?, version=version+1, state='RUNNING' WHERE id=?")
                .params(answer, id).update();
        record(id, row.version, Stage.REQUIREMENTS, 0, "CLARIFIED");
        initialize(id, row.version + 1, Stage.graph(), "CLARIFICATION", "engineer", "Clarified", row.version);
    }

    List<UUID> running(String provider) {
        return db.sql("SELECT id FROM orchestration.workflow WHERE state='RUNNING' AND provider=? ORDER BY created_at")
                .param(provider).query(UUID.class).list();
    }

    private record Row(String requirement, String answer, String provider, String state, int version) {}

    private Row lock(UUID id) {
        return db.sql("SELECT * FROM orchestration.workflow WHERE id=? FOR UPDATE").param(id)
                .query((rs, n) -> new Row(rs.getString("requirement"), rs.getString("answer"),
                        rs.getString("provider"), rs.getString("state"), rs.getInt("version")))
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional
    public Workflow read(UUID id) {
        var row = lock(id);
        var history = db.sql("SELECT * FROM orchestration.history WHERE workflow_id=? ORDER BY sequence_id")
                .param(id).query((rs, n) -> new Decision(rs.getLong("sequence_id"), rs.getInt("version"),
                        rs.getString("stage"), rs.getInt("attempt"), rs.getString("action"),
                        rs.getTimestamp("recorded_at").toInstant())).list();
        return new Workflow(id, row.requirement, row.answer, row.state, row.provider, row.version,
                tasks(id, row.version), history);
    }

    List<Task> tasks(UUID id, int version) {
        var edges = new EnumMap<Stage, List<Stage>>(Stage.class);
        db.sql("SELECT stage, prerequisite FROM orchestration.edge WHERE workflow_id=? AND version=? ORDER BY prerequisite")
                .params(id, version).query(rs -> {
                    edges.computeIfAbsent(Stage.valueOf(rs.getString(1)), key -> new ArrayList<>())
                            .add(Stage.valueOf(rs.getString(2)));
                });
        return db.sql("SELECT * FROM orchestration.task WHERE workflow_id=? AND version=? ORDER BY stage")
                .params(id, version).query((rs, n) -> {
                    Stage stage = Stage.valueOf(rs.getString("stage"));
                    return new Task(stage, rs.getString("state"), rs.getInt("attempt"),
                            edges.getOrDefault(stage, List.of()), rs.getString("output_text"),
                            rs.getString("instruction"), rs.getObject("reused_from", Integer.class),
                            rs.getTimestamp("retry_at") == null ? null : rs.getTimestamp("retry_at").toInstant());
                }).list();
    }

    @Transactional
    public Optional<Claim> claim(UUID id, Instant now) {
        var row = lock(id);
        if (!row.state.equals("RUNNING")) return Optional.empty();
        int version = row.version;
        var expired = db.sql("""
                SELECT stage, attempt FROM orchestration.task WHERE workflow_id=? AND version=?
                AND state='RUNNING' AND lease_until<=?
                """).params(id, version, Timestamp.from(now))
                .query((rs, n) -> Map.entry(Stage.valueOf(rs.getString(1)), rs.getInt(2))).list();
        for (var entry : expired) {
            record(id, version, entry.getKey(), entry.getValue(), "LEASE_EXPIRED");
            if (!row.provider.startsWith("replay:") || entry.getValue() >= 3) {
                stop(id, version, "SAFE_STOPPED");
                return Optional.empty();
            }
            db.sql("UPDATE orchestration.task SET state='PENDING', lease_until=NULL WHERE workflow_id=? AND version=? AND stage=?")
                    .params(id, version, entry.getKey().name()).update();
        }
        var tasks = tasks(id, version);
        var outputs = new EnumMap<Stage, String>(Stage.class);
        tasks.stream().filter(t -> t.state().equals("SUCCEEDED")).forEach(t -> outputs.put(t.stage(), t.output()));
        for (var task : tasks) {
            if (!task.state().equals("PENDING") || !outputs.keySet().containsAll(task.requires())) continue;
            if (task.retryAt() != null && now.isBefore(task.retryAt())) continue;
            var inputs = new EnumMap<Stage, String>(Stage.class);
            for (Stage stage : task.requires()) inputs.put(stage, outputs.get(stage));
            int attempt = task.attempt() + 1;
            db.sql("""
                    UPDATE orchestration.task SET state='RUNNING', attempt=?, lease_until=?, retry_at=NULL
                    WHERE workflow_id=? AND version=? AND stage=?
                    """).params(attempt, Timestamp.from(now.plusSeconds(120)), id, version, task.stage().name()).update();
            record(id, version, task.stage(), attempt, "CLAIMED");
            return Optional.of(new Claim(id, version, task.stage(), attempt, row.requirement, row.answer, inputs, task.instruction()));
        }
        return Optional.empty();
    }

    @Transactional
    public boolean fail(Claim claim, Failure failure, Instant now) {
        UUID id = claim.id();
        var row = lock(id);
        if (row.version != claim.version() || !row.state.equals("RUNNING")) return false;
        boolean retry = claim.attempt() <= failure.retries;
        // PostgreSQL and H2 store timestamps with microsecond precision.
        Timestamp retryAt = retry ? Timestamp.from(now.truncatedTo(java.time.temporal.ChronoUnit.MICROS)
                .plusSeconds(1L << (claim.attempt() - 1))) : null;
        int updated = db.sql("""
                UPDATE orchestration.task SET state=?, retry_at=?, lease_until=NULL
                WHERE workflow_id=? AND version=? AND stage=? AND attempt=? AND state='RUNNING' AND lease_until>?
                """).params(retry ? "PENDING" : "FAILED", retryAt, id, row.version, claim.stage().name(),
                        claim.attempt(), Timestamp.from(now)).update();
        if (updated != 1) return false;
        record(id, row.version, claim.stage(), claim.attempt(), failure + (retry ? " RETRY_SCHEDULED" : " HALTED"));
        if (!retry) stop(id, row.version, "SAFE_STOPPED");
        return true;
    }

    @Transactional
    public boolean finish(Claim claim, Result result, Instant now) {
        if (result == null) return fail(claim, Failure.PERMANENT, now);
        UUID id = claim.id();
        var row = lock(id);
        if (row.version != claim.version() || !row.state.equals("RUNNING")) return false;
        boolean question = result.question() != null && !result.question().isBlank();
        String state = question ? "BLOCKED" : "SUCCEEDED";
        int updated = db.sql("""
                UPDATE orchestration.task SET state=?, output_text=?, lease_until=NULL
                WHERE workflow_id=? AND version=? AND stage=? AND attempt=? AND state='RUNNING' AND lease_until>?
                """).params(state, question ? result.question() : result.artifact(),
                        id, row.version, claim.stage().name(), claim.attempt(), Timestamp.from(now)).update();
        if (updated == 0) return false;
        record(id, row.version, claim.stage(), claim.attempt(), state);
        if (question) stop(id, row.version, "WAITING_FOR_CLARIFICATION");
        else if (ReviewPolicy.requiresReview(claim.stage())) {
            stop(id, row.version, "WAITING_FOR_APPROVAL");
            issue(read(id), claim.stage());
        }
        return true;
    }

    public List<Review> reviews(UUID id) {
        return db.sql("SELECT * FROM orchestration.review WHERE workflow_id=? ORDER BY expires_at")
                .param(id).query((rs, n) -> {
                    Timestamp decided = rs.getTimestamp("decided_at");
                    return new Review(rs.getObject("id", UUID.class), id, rs.getInt("version"),
                            Stage.valueOf(rs.getString("stage")), rs.getString("digest"),
                            rs.getString("policy_version"), rs.getTimestamp("expires_at").toInstant(),
                            rs.getString("status"), rs.getString("reviewer"), rs.getString("reason"),
                            decided == null ? null : decided.toInstant());
                }).list();
    }

    Review issue(Workflow workflow, Stage stage) {
        UUID review = UUID.randomUUID();
        db.sql("""
                INSERT INTO orchestration.review(id, workflow_id, version, stage, digest,
                    policy_version, expires_at, status) VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')
                """).params(review, workflow.id(), workflow.version(), stage.name(),
                        ReviewPolicy.digest(workflow, stage), ReviewPolicy.VERSION,
                        Timestamp.from(Instant.now().plusSeconds(1800))).update();
        record(workflow.id(), workflow.version(), stage, 0, "REVIEW_REQUESTED " + review);
        return pending(workflow);
    }

    private Review pending(Workflow workflow) {
        if (!workflow.state().equals("WAITING_FOR_APPROVAL")) throw conflict();
        return reviews(workflow.id()).stream().filter(r -> r.status().equals("PENDING")
                && r.version() == workflow.version()).findFirst().orElseThrow(WorkflowStore::conflict);
    }

    private boolean current(Workflow workflow, Review review) {
        return ReviewPolicy.VERSION.equals(review.policyVersion()) && Instant.now().isBefore(review.expiresAt())
                && ReviewPolicy.requiresReview(review.stage())
                && ReviewPolicy.digest(workflow, review.stage()).equals(review.digest());
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Review is no longer applicable");
    }

    @Transactional
    public Review renew(UUID id, String actor) {
        Workflow workflow = read(id);
        Review review = pending(workflow);
        if (current(workflow, review)) throw conflict();
        db.sql("UPDATE orchestration.review SET status='SUPERSEDED' WHERE id=?").param(review.id()).update();
        record(id, workflow.version(), review.stage(), 0, "RENEWED " + review.id() + " by " + actor);
        return issue(workflow, review.stage());
    }

    @Transactional
    public Workflow decide(UUID reviewId, String digest, String reason, String actor, boolean approve) {
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a decision reason");
        }
        UUID id = db.sql("SELECT workflow_id FROM orchestration.review WHERE id=?")
                .param(reviewId).query(UUID.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // read() locks the workflow until this transaction commits, serializing competing decisions.
        Workflow workflow = read(id);
        Review review = pending(workflow);
        if (!review.id().equals(reviewId) || !review.digest().equals(digest) || !current(workflow, review)) {
            throw conflict();
        }
        String decision = approve ? "APPROVED" : "REJECTED";
        db.sql("""
                UPDATE orchestration.review SET status=?, reviewer=?, reason=?, decided_at=CURRENT_TIMESTAMP
                WHERE id=?
                """).params(decision, actor, reason.strip(), reviewId).update();
        record(id, workflow.version(), review.stage(), 0, decision + " " + reviewId + " by " + actor);
        String next = !approve ? "SAFE_STOPPED" : review.stage() == Stage.ARCHITECTURE ? "RUNNING" : "DRAFT_APPROVED";
        stop(id, workflow.version(), next);
        return read(id);
    }

    private void stop(UUID id, int version, String state) {
        db.sql("UPDATE orchestration.workflow SET state=? WHERE id=?").params(state, id).update();
        db.sql("UPDATE orchestration.task SET state='CANCELLED', lease_until=NULL WHERE workflow_id=? AND version=? AND state='RUNNING'")
                .params(id, version).update();
        record(id, version, null, 0, state);
    }

    void record(UUID id, int version, Stage stage, int attempt, String action) {
        db.sql("""
                INSERT INTO orchestration.history(workflow_id, version, stage, attempt, action, recorded_at)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """).params(id, version, stage == null ? null : stage.name(), attempt, action).update();
    }
}
