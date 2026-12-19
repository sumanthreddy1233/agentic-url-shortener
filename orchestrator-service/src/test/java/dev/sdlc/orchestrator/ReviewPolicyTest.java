package dev.sdlc.orchestrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReviewPolicyTest {
    private final UUID id = UUID.randomUUID();

    @Test
    void architectureAndSummaryRemainMandatoryReviewPoints() {
        assertThat(Arrays.stream(Stage.values()).filter(ReviewPolicy::requiresReview))
                .containsExactly(Stage.ARCHITECTURE, Stage.SUMMARY);
    }

    @Test
    void reviewIsScopedToPlanGateAndModel() {
        var original = snapshot(2, "replay:v1", null, null, List.of(Stage.PLAN));
        var digest = ReviewPolicy.digest(original, Stage.SUMMARY);
        assertThat(ReviewPolicy.digest(original, Stage.ARCHITECTURE)).isNotEqualTo(digest);
        assertThat(ReviewPolicy.digest(snapshot(3, "replay:v1", null, null, List.of(Stage.PLAN)), Stage.SUMMARY))
                .isNotEqualTo(digest);
        assertThat(ReviewPolicy.digest(snapshot(2, "openai:test:v1", null, null, List.of(Stage.PLAN)), Stage.SUMMARY))
                .isNotEqualTo(digest);
    }

    @Test
    void sameDraftWithNewDependenciesOrProvenanceNeedsReview() {
        var inputs = List.of(Stage.PLAN);
        var original = snapshot(2, "replay:v1", null, null, inputs);
        var digest = ReviewPolicy.digest(original, Stage.SUMMARY);
        for (var revised : List.of(
                snapshot(2, "replay:v1", "Cover warm cache", null, inputs),
                snapshot(2, "replay:v1", null, 1, inputs),
                snapshot(2, "replay:v1", null, null, List.of(Stage.PLAN, Stage.IMPLEMENTATION)))) {
            assertThat(ReviewPolicy.digest(revised, Stage.SUMMARY)).isNotEqualTo(digest);
        }
    }

    private Workflow snapshot(int version, String provider, String instruction, Integer source, List<Stage> inputs) {
        var draft = new Workflow.Task(Stage.TESTS, "SUCCEEDED", 1, inputs, "Check 410", instruction, source, null);
        return new Workflow(id, "Add expiration", null, "WAITING_FOR_APPROVAL", provider, version,
                List.of(draft), List.of());
    }
}
