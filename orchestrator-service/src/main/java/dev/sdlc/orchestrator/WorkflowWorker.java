package dev.sdlc.orchestrator;

import java.time.Instant;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "workflow.scheduling", matchIfMissing = true)
class WorkflowWorker {
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final AtomicInteger active = new AtomicInteger();
    private final WorkflowStore store;
    private final EngineeringAgents agents;

    WorkflowWorker(WorkflowStore store, EngineeringAgents agents) {
        this.store = store;
        this.agents = agents;
    }

    @Scheduled(fixedDelay = 250)
    void tick() {
        for (var id : store.running(agents.provider())) {
            while (active.get() < 4) {
                var next = store.claim(id, Instant.now());
                if (next.isEmpty()) break;
                var claim = next.get();
                active.incrementAndGet();
                workers.execute(() -> {
                    try {
                        Workflow.Result result;
                        try {
                            result = agents.run(claim);
                        } catch (Exception failure) {
                            store.fail(claim, Failure.classify(failure), Instant.now());
                            return;
                        }
                        store.finish(claim, result, Instant.now());
                    } finally {
                        active.decrementAndGet();
                    }
                });
            }
            if (active.get() == 4) break;
        }
    }

    @PreDestroy
    void shutdown() {
        workers.shutdownNow();
    }
}
