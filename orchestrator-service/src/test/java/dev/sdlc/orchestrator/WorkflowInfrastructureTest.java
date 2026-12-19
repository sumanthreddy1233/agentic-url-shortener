package dev.sdlc.orchestrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// JUnit runs afterAll in reverse extension order. Stop the worker before PostgreSQL.
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "workflow.scheduling=true", "workflow.mode=replay"})
class WorkflowInfrastructureTest {
    @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", postgres::getJdbcUrl);
        properties.add("spring.datasource.username", postgres::getUsername);
        properties.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired TestRestTemplate http;

    private JsonNode get(String path) {
        return http.withBasicAuth("engineer", "test-engineer").getForObject(path, JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String path, String actor, Object body) {
        var headers = new HttpHeaders();
        headers.setBasicAuth(actor, "test-" + actor);
        headers.set("X-Workflow-Request", "1");
        return http.postForEntity(path, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private String start(String requirement) {
        var created = post("/api/v1/workflows", "engineer", Map.of("requirement", requirement));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(created.getBody().path("provider").asText()).isEqualTo("replay:v1");
        return "/api/v1/workflows/" + created.getBody().required("id").asText();
    }

    private void waitFor(String path, String state) {
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> assertThat(get(path).path("state").asText()).isEqualTo(state));
    }

    private JsonNode gate(String path, int version, String stage) {
        waitFor(path, "WAITING_FOR_APPROVAL");
        var reviews = get(path + "/approvals").findParents("status").stream()
                .filter(r -> "PENDING".equals(r.path("status").asText())).toList();
        assertThat(reviews).hasSize(1);
        var review = reviews.getFirst();
        assertThat(review.path("version").asInt()).isEqualTo(version);
        assertThat(review.path("stage").asText()).isEqualTo(stage);
        return review;
    }

    private HttpStatusCode decide(JsonNode review, String action) {
        return post("/api/v1/approvals/" + review.required("id").asText() + "/" + action,
                "reviewer", Map.of("digest", review.required("digest").asText(), "reason", "Replay test"))
                .getStatusCode();
    }

    private void approve(String path, int version, String stage) {
        assertThat(decide(gate(path, version, stage), "approve")).isEqualTo(HttpStatus.OK);
    }

    @Test
    void greenfieldWorkflowRequiresTwoIndependentDecisions() {
        String path = start("Create a URL shortener with HTTP redirects");
        approve(path, 1, "ARCHITECTURE");
        approve(path, 1, "SUMMARY");
        var result = get(path);
        assertThat(result.path("state").asText()).isEqualTo("DRAFT_APPROVED");
        assertThat(result.path("tasks").findValuesAsText("state")).hasSize(Stage.values().length)
                .containsOnly("SUCCEEDED");
    }

    @Test
    void ambiguousRequestCannotAdvanceBeforeClarification() {
        String path = start("Make links enterprise ready");
        waitFor(path, "WAITING_FOR_CLARIFICATION");
        assertThat(get(path + "/approvals").size()).isZero();
        assertThat(get(path + "/graph").findValuesAsText("state")).containsOnly("BLOCKED", "PENDING");
        var answer = Map.of("answer", "Return HTTP 410 at expiration");
        assertThat(post(path + "/clarifications", "engineer", answer).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(post(path + "/clarifications", "engineer", answer).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(decide(gate(path, 2, "ARCHITECTURE"), "reject")).isEqualTo(HttpStatus.OK);
        waitFor(path, "SAFE_STOPPED");
    }

    @Test
    void brownfieldChangeSupersedesReviewAndRestoresEarlierPlan() {
        String path = start("Support link expiration in the existing URL shortener");
        approve(path, 1, "ARCHITECTURE");
        var stale = gate(path, 1, "SUMMARY");
        var snapshot = get(path + "/snapshot");
        assertThat(snapshot.path("reviewCurrent").asBoolean()).isTrue();
        assertThat(snapshot.path("approvals").findValuesAsText("digest")).contains(stale.path("digest").asText());
        var change = Map.of("expectedVersion", 1, "stage", "TESTS", "afterImplementation", true,
                "instruction", "Check warm cache", "reason", "Verify the implementation draft");
        var revised = post(path + "/replan", "engineer", change);
        assertThat(revised.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(revised.getBody().path("tasks").findValues("reusedFrom").stream()
                .filter(n -> n.asInt() == 1)).hasSize(7);
        assertThat(decide(stale, "approve")).isEqualTo(HttpStatus.CONFLICT);
        approve(path, 2, "ARCHITECTURE");
        gate(path, 2, "SUMMARY");
        var rollback = Map.of("expectedVersion", 2, "targetVersion", 1, "reason", "Restore initial draft");
        assertThat(post(path + "/rollback", "engineer", rollback).getStatusCode()).isEqualTo(HttpStatus.OK);
        approve(path, 3, "ARCHITECTURE");
        approve(path, 3, "SUMMARY");
        assertThat(get(path + "/plans").findValuesAsText("kind")).containsExactly("INITIAL", "REPLAN", "ROLLBACK");
        var entry = get("/api/v1/workflows").path("workflows").findParents("id").stream()
                .filter(row -> path.endsWith(row.path("id").asText())).findFirst().orElseThrow();
        assertThat(entry.path("version").asInt()).isEqualTo(3);
        assertThat(entry.path("rollbacks").asInt()).isEqualTo(1);
        assertThat(entry.path("state").asText()).isEqualTo("DRAFT_APPROVED");
        assertThat(get(path + "/plans/2/graph").findValuesAsText("output")).anyMatch(s -> s.contains("Check warm cache"));
        assertThat(get(path + "/graph").findValuesAsText("output")).noneMatch(s -> s.contains("Check warm cache"));
    }

    @Test
    void onlyOneConcurrentReviewerDecisionCommits() throws Exception {
        String path = start("Create a mapping with a custom alias");
        var review = gate(path, 1, "ARCHITECTURE");
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = List.of("approve", "reject").stream().map(action -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return decide(review, action);
            })).toList();
            var approved = requests.getFirst().get(20, TimeUnit.SECONDS);
            var rejected = requests.getLast().get(20, TimeUnit.SECONDS);
            assertThat(List.of(approved, rejected)).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
            if (approved.is2xxSuccessful()) gate(path, 1, "SUMMARY");
            else waitFor(path, "SAFE_STOPPED");
        }
    }
}
