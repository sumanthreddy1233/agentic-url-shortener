package dev.sdlc.orchestrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.address=127.0.0.1")
class ReviewHttpTest {
    @Autowired TestRestTemplate client;
    @Autowired WorkflowStore store;
    @Autowired EngineeringAgents agents;

    @Test
    void serverPreservesConflictStatusForAnObsoleteReview() throws Exception {
        var id = store.create("Support expiration", agents.provider());
        for (int i = 0; i < 4; i++) {
            var claim = store.claim(id, Instant.now()).orElseThrow();
            store.finish(claim, agents.run(claim), Instant.now());
        }
        var review = store.reviews(id).getFirst();
        var headers = new HttpHeaders();
        headers.set("X-Workflow-Request", "1");
        headers.setBasicAuth("reviewer", "test-reviewer");
        var request = new HttpEntity<>(Map.of("digest", review.digest(), "reason", "Reviewed"), headers);
        String path = "/api/v1/approvals/" + review.id() + "/approve";
        assertThat(client.postForEntity(path, request, String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(client.postForEntity(path, request, String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }
}
