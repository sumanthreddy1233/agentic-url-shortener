package dev.sdlc.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.kafka.core.KafkaTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("infra")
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
    void malformedClickIsQuarantinedAndNextClickStillCounts() throws Exception {
        String invalid = "{\"code\":\"recover\"}";
        String valid = """
                {"eventId":"af789e01-e59c-4251-8506-15317ec7d99c","code":"recover","occurredAt":"2026-02-01T00:00:00Z"}
                """;
        var partition = new TopicPartition("url.clicked.dlt.v1", 0);
        try (var consumer = new KafkaConsumer<String, String>(
                Map.of("bootstrap.servers", kafka.getBootstrapServers(), "enable.auto.commit", false),
                new StringDeserializer(), new StringDeserializer())) {
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            producer.send("url.clicked.v1", "recover", invalid).get(15, TimeUnit.SECONDS);
            producer.send("url.clicked.v1", "recover", valid).get(15, TimeUnit.SECONDS);
            await().pollInSameThread().atMost(Duration.ofSeconds(30)).until(() -> {
                var records = consumer.poll(Duration.ofMillis(500));
                return records.records(partition).stream().anyMatch(record ->
                        "recover".equals(record.key()) && invalid.equals(record.value()));
            });
            await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
                var stats = analytics.stats("recover");
                assertThat(stats.clicks()).isEqualTo(1);
                assertThat(stats.lastClick()).isEqualTo(java.time.Instant.parse("2026-02-01T00:00:00Z"));
            });
        }
    }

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
