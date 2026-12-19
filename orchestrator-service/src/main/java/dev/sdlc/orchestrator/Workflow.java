package dev.sdlc.orchestrator;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record Workflow(UUID id, String requirement, String answer, String state, String provider, int version,
                List<Task> tasks, List<Decision> history) {
    record Task(Stage stage, String state, int attempt, List<Stage> requires, String output) {}
    record Decision(long sequence, int version, String stage, int attempt, String action, Instant at) {}
    record Claim(UUID id, int version, Stage stage, int attempt, String requirement, String answer,
                 Map<Stage, String> inputs) {}
    record Result(String artifact, String question) {
        Result {
            if (artifact == null || artifact.isBlank() || artifact.length() > 16000
                    || (question != null && question.length() > 1000)) {
                throw new IllegalArgumentException("Invalid agent output");
            }
        }
    }
}
