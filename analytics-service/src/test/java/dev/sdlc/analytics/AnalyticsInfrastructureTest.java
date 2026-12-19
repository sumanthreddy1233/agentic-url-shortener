package dev.sdlc.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import org.springframework.kafka.core.KafkaTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@ActiveProfiles("infra")
@Testcontainers(disabledWithoutDocker = true)
class AnalyticsInfrastructureTest {
    @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired ClickAnalytics analytics;
    @Autowired KafkaTemplate<String, String> producer;

    @Test
    void deduplicatesRedeliveryAndKeepsLatestTimestamp() throws Exception {
        String first = """
                {"eventId":"b65c3755-6698-4476-a1d0-d80000000001","code":"abc","occurredAt":"2026-01-01T00:00:00Z"}
                """;
        producer.send("url.clicked.v1", "abc", first).get();
        producer.send("url.clicked.v1", "abc", first).get();
        producer.send("url.clicked.v1", "abc", first.replace("0001", "0002").replace("2026", "2025")).get();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var stats = analytics.stats("abc");
            assertThat(stats.clicks()).isEqualTo(2);
            assertThat(stats.lastClick()).isEqualTo(java.time.Instant.parse("2026-01-01T00:00:00Z"));
        });
    }
}
