package dev.sdlc.orchestrator;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@AutoConfigureMockMvc
class RecoveryTest {
    @Autowired WorkflowStore store;
    @Autowired EngineeringAgents agents;
    @Autowired PlanRevisions plans;
    @Autowired MockMvc mvc;
    private final Instant start = Instant.now();

    private UUID create() {
        return store.create("Support link expiration", agents.provider());
    }

    private void run(UUID id, int count) throws Exception {
        for (int i = 0; i < count; i++) {
            var claim = store.claim(id, start).orElseThrow();
            assertThat(store.finish(claim, agents.run(claim), start)).isTrue();
        }
    }

    private void approve(UUID id) {
        var review = store.reviews(id).getLast();
        store.decide(review.id(), review.digest(), "Checked", "reviewer", true);
    }

    private Workflow.Task task(Workflow workflow, Stage stage) {
        return workflow.tasks().stream().filter(t -> t.stage() == stage).findFirst().orElseThrow();
    }

    @Test
    void revisedDependencyInvalidatesConsumersAndRollbackRestoresOriginalGraph() throws Exception {
        UUID id = create();
        run(id, 4);
        approve(id);
        run(id, 6);
        var old = store.reviews(id).getLast();
        String request = """
                {"expectedVersion":1,"stage":"TESTS","instruction":"Check cached redirects",
                 "afterImplementation":true,"reason":"Exercise final diff"}
                """;
        String url = "/api/v1/workflows/" + id + "/replan";
        mvc.perform(post(url).with(httpBasic("reviewer", "test-reviewer")).header("X-Workflow-Request", "1")
                .contentType("application/json").content(request)).andExpect(status().isForbidden());
        mvc.perform(post(url).with(httpBasic("engineer", "test-engineer")).header("X-Workflow-Request", "1")
                .contentType("application/json").content(request)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
        var revised = store.read(id);
        assertThat(store.claim(id, start)).isEmpty();
        assertThatThrownBy(() -> store.decide(old.id(), old.digest(), "stale", "reviewer", true))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(task(revised, Stage.TESTS).requires()).contains(Stage.IMPLEMENTATION);
        assertThat(task(revised, Stage.DOCUMENTATION).reusedFrom()).isEqualTo(1);
        assertThat(revised.tasks()).filteredOn(t -> t.state().equals("PENDING"))
                .extracting(Workflow.Task::stage).containsExactlyInAnyOrder(Stage.TESTS, Stage.VALIDATION, Stage.SUMMARY);
        approve(id);
        run(id, 3);
        assertThat(task(store.read(id), Stage.TESTS).output()).contains("Check cached redirects");
        var restored = plans.rollback(id, new PlanRevisions.Rollback(2, 1, "Restore baseline"), "engineer");
        assertThat(restored.version()).isEqualTo(3);
        assertThat(restored.state()).isEqualTo("WAITING_FOR_APPROVAL");
        assertThat(task(restored, Stage.TESTS).requires()).doesNotContain(Stage.IMPLEMENTATION);
        assertThat(task(restored, Stage.TESTS).output()).doesNotContain("Check cached redirects");
        assertThat(plans.plans(id)).extracting(PlanRevisions.Plan::kind).containsExactly("INITIAL", "REPLAN", "ROLLBACK");
        approve(id);
        run(id, 1);
        assertThat(store.read(id).state()).isEqualTo("WAITING_FOR_APPROVAL");
    }

    @Test
    void replacingRequirementFencesRunningWorkersAndLimitsRevisions() throws Exception {
        UUID id = create();
        run(id, 1);
        var late = store.claim(id, start).orElseThrow();
        for (int i = 1; i <= 3; i++) {
            var change = new PlanRevisions.Change(i, Stage.REQUIREMENTS, "New target " + i, "Scope", false);
            var result = plans.replan(id, change, "engineer");
            assertThat(result.tasks()).allMatch(t -> t.state().equals("PENDING"));
            assertThatThrownBy(() -> plans.replan(id, change, "engineer")).isInstanceOf(ResponseStatusException.class);
        }
        assertThat(store.finish(late, agents.run(late), start)).isFalse();
        assertThat(store.fail(late, Failure.TRANSIENT, start)).isFalse();
        assertThatThrownBy(() -> plans.rollback(id, new PlanRevisions.Rollback(4, 1, "budget"), "engineer"))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(store.read(id).version()).isEqualTo(4);
    }

    @Test
    void transientRetriesRespectBackoffAndStopAtBudget() {
        UUID id = create();
        Instant now = start;
        for (int i = 1; i <= 4; i++) {
            var claim = store.claim(id, now).orElseThrow();
            assertThat(claim.attempt()).isEqualTo(i);
            assertThat(store.fail(claim, Failure.TRANSIENT, now)).isTrue();
            assertThat(store.fail(claim, Failure.TRANSIENT, now)).isFalse();
            now = now.plusSeconds(1L << (i - 1));
            assertThat(store.claim(id, now.minusMillis(1))).isEmpty();
        }
        assertThat(store.read(id).state()).isEqualTo("SAFE_STOPPED");
        assertThat(store.claim(id, now)).isEmpty();
    }

    @Test
    void permanentFailureCancelsParallelBranch() throws Exception {
        UUID id = create();
        run(id, 1);
        var left = store.claim(id, start).orElseThrow();
        var right = store.claim(id, start).orElseThrow();
        store.fail(left, Failure.classify(new SecurityException()), start);
        assertThat(store.finish(right, agents.run(right), start)).isFalse();
        assertThat(task(store.read(id), right.stage()).state()).isEqualTo("CANCELLED");
    }
}
