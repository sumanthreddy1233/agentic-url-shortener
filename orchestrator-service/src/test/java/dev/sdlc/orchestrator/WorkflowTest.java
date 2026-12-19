package dev.sdlc.orchestrator;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class WorkflowTest {
    @Autowired WorkflowStore store;
    @Autowired EngineeringAgents agents;
    @Autowired MockMvc mvc;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
    private final Instant now = Instant.now();

    @Test
    void rejectsCycleAndMissingGate() {
        var graph = new ArrayList<>(Stage.graph());
        graph.set(0, new Stage.Node(Stage.REQUIREMENTS, List.of(Stage.SUMMARY)));
        assertThatThrownBy(() -> Stage.validate(graph)).hasMessageContaining("Cyclic");
        graph.set(0, new Stage.Node(Stage.REQUIREMENTS, List.of()));
        graph.set(Stage.SUMMARY.ordinal(), new Stage.Node(Stage.SUMMARY, List.of()));
        assertThatThrownBy(() -> Stage.validate(graph)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void clarificationAndDraftLifecycle() throws Exception {
        var response = mvc.perform(post("/api/v1/workflows").with(httpBasic("engineer", "test-engineer"))
                .header("X-Workflow-Request", "1").contentType("application/json")
                .content("{\"requirement\":\"Make it enterprise ready\"}"))
                .andExpect(status().isAccepted()).andReturn().getResponse();
        UUID id = UUID.fromString(json.readTree(response.getContentAsString()).get("id").asText());
        runOne(id);
        assertThat(store.read(id).state()).isEqualTo("WAITING_FOR_CLARIFICATION");
        assertThat(store.claim(id, now)).isEmpty();
        mvc.perform(post("/api/v1/workflows/" + id + "/clarifications").with(httpBasic("engineer", "test-engineer"))
                .header("X-Workflow-Request", "1").contentType("application/json")
                .content("{\"answer\":\"Return 410 at expiration\"}"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.version").value(2));
        for (int i = 0; i < 4; i++) runOne(id);
        assertThat(store.claim(id, now)).isEmpty();
        var architecture = store.reviews(id).getFirst();
        decision(architecture, "engineer", "approve", architecture.digest()).andExpect(status().isForbidden());
        decision(architecture, "reviewer", "approve", "wrong").andExpect(status().isConflict());
        decision(architecture, "reviewer", "approve", architecture.digest())
                .andExpect(jsonPath("$.state").value("RUNNING"));
        decision(architecture, "reviewer", "reject", architecture.digest()).andExpect(status().isConflict());
        for (int i = 4; i < Stage.values().length; i++) runOne(id);
        var workflow = store.read(id);
        assertThat(workflow.state()).isEqualTo("WAITING_FOR_APPROVAL");
        assertThat(workflow.history()).extracting(Workflow.Decision::action).contains("CLARIFIED");
        assertThat(workflow.tasks()).allMatch(t -> t.state().equals("SUCCEEDED"));
        mvc.perform(get("/api/v1/workflows/" + id + "/graph").with(httpBasic("reviewer", "test-reviewer")))
                .andExpect(status().isOk());
        var summary = store.reviews(id).getLast();
        assertThat(summary.stage()).isEqualTo(Stage.SUMMARY);
        decision(summary, "reviewer", "approve", summary.digest()).andExpect(jsonPath("$.state").value("DRAFT_APPROVED"));
        assertThat(store.reviews(id)).allMatch(r -> "reviewer".equals(r.reviewer()) && r.decidedAt() != null);
    }

    @Autowired org.springframework.jdbc.core.simple.JdbcClient jdbc;

    @Test
    void expiredAndChangedReviewsCannotAuthorizeWork() throws Exception {
        var id = store.create("Add expiration support", agents.provider());
        for (int i = 0; i < 4; i++) runOne(id);
        var original = store.reviews(id).getFirst();
        jdbc.sql("UPDATE orchestration.review SET expires_at=CURRENT_TIMESTAMP WHERE id=?").param(original.id()).update();
        decision(original, "reviewer", "approve", original.digest()).andExpect(status().isConflict());
        var fresh = store.renew(id, "engineer");
        jdbc.sql("UPDATE orchestration.task SET output_text='changed' WHERE workflow_id=? AND stage='ARCHITECTURE'")
                .param(id).update();
        decision(fresh, "reviewer", "approve", fresh.digest()).andExpect(status().isConflict());
        var replacement = store.renew(id, "engineer");
        decision(replacement, "reviewer", "reject", replacement.digest())
                .andExpect(jsonPath("$.state").value("SAFE_STOPPED"));
        assertThat(store.claim(id, now)).isEmpty();
    }

    @Test
    void unauthenticatedReadsAndCrossSiteWritesFail() throws Exception {
        mvc.perform(get("/api/v1/workflows/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/workflows").with(httpBasic("engineer", "test-engineer")))
                .andExpect(status().isForbidden());
    }

    private org.springframework.test.web.servlet.ResultActions decision(ReviewPolicy.Review review, String actor,
                                                                     String action, String digest) throws Exception {
        return mvc.perform(post("/api/v1/approvals/" + review.id() + "/" + action)
                .with(httpBasic(actor, "test-" + actor)).header("X-Workflow-Request", "1")
                .contentType("application/json").content(json.writeValueAsString(
                        Map.of("digest", digest, "reason", "Reviewed draft"))));
    }

    @Test
    void concurrentClaimsAndJoin() throws Exception {
        var id = store.create("Implement link expiration", agents.provider());
        runOne(id);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var left = pool.submit(() -> store.claim(id, now).orElseThrow());
            var right = pool.submit(() -> store.claim(id, now).orElseThrow());
            var a = left.get();
            var b = right.get();
            assertThat(List.of(a.stage(), b.stage())).containsExactlyInAnyOrder(Stage.REPOSITORY, Stage.RISK);
            assertThat(store.finish(a, agents.run(a), now)).isTrue();
            assertThat(store.claim(id, now)).isEmpty();
            assertThat(store.finish(b, agents.run(b), now)).isTrue();
            var join = store.claim(id, now).orElseThrow();
            assertThat(join.stage()).isEqualTo(Stage.ARCHITECTURE);
            assertThat(join.inputs()).containsKeys(Stage.REPOSITORY, Stage.RISK);
        }
    }

    @Test
    void staleCompletionCannotOverwriteRecovery() throws Exception {
        var id = store.create("Implement link expiration", agents.provider());
        var original = store.claim(id, now).orElseThrow();
        Instant later = now.plusSeconds(121);
        var recovered = store.claim(id, later).orElseThrow();
        assertThat(recovered.attempt()).isEqualTo(2);
        assertThat(store.finish(original, agents.run(original), later)).isFalse();
        assertThat(store.finish(recovered, agents.run(recovered), later)).isTrue();
        assertThat(store.finish(recovered, agents.run(recovered), later)).isFalse();
    }

    @Test
    void uncertainLiveAttemptStops() {
        var id = store.create("Implement link expiration", "openai:test:v1");
        store.claim(id, now);
        assertThat(store.claim(id, now.plusSeconds(121))).isEmpty();
        assertThat(store.read(id).state()).isEqualTo("SAFE_STOPPED");
    }

    private void runOne(UUID id) throws Exception {
        var claim = store.claim(id, now).orElseThrow();
        assertThat(store.finish(claim, agents.run(claim), now)).isTrue();
    }
}
