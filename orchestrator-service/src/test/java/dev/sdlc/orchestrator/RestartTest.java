package dev.sdlc.orchestrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

class RestartTest {
    @Test
    void resumesAfterClosingAndReopeningFileDatabase(@TempDir Path directory) {
        UUID id;
        try (var first = open(directory)) {
            var store = first.getBean(WorkflowStore.class);
            id = store.create("Create short URLs", "replay:v1");
            var claim = store.claim(id, Instant.now()).orElseThrow();
            store.finish(claim, new Workflow.Result("Preserve this output", null), Instant.now());
        }
        try (var second = open(directory)) {
            var store = second.getBean(WorkflowStore.class);
            assertThat(store.running("replay:v1")).contains(id);
            var next = store.claim(id, Instant.now()).orElseThrow();
            assertThat(next.inputs()).containsEntry(Stage.REQUIREMENTS, "Preserve this output");
            assertThat(next.stage()).isIn(Stage.RISK, Stage.REPOSITORY);
        }
    }

    private ConfigurableApplicationContext open(Path folder) {
        return new SpringApplicationBuilder(OrchestratorApplication.class)
                .web(WebApplicationType.NONE).run("--spring.datasource.url=jdbc:h2:file:"
                        + folder.resolve("workflow") + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
    }
}
