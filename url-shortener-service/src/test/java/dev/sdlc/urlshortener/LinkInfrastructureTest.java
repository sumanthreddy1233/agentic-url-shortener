package dev.sdlc.urlshortener;

import static org.assertj.core.api.Assertions.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.GenericContainer;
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
class LinkInfrastructureTest {
    @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", redis::getFirstMappedPort);
    }

    @Container static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    @Autowired LinkService links;
    @Autowired LinkCache cache;
    @Autowired JdbcClient db;

    @Test
    void persistsWarmsAndEvicts() {
        var link = links.create("https://example.org", "demo", null);
        assertThat(links.resolve("demo")).isEqualTo(link.originalUrl());
        assertThat(cache.get("demo")).isPresent();
        links.deactivate("demo");
        assertThat(cache.get("demo")).isEmpty();
        assertThat(links.metadata("demo").active()).isFalse();
        assertThatThrownBy(() -> links.create("https://example.org/new", "demo", null))
                .isInstanceOf(LinkException.class);
        org.awaitility.Awaitility.await().until(() ->
                db.sql("SELECT count(*) FROM shortener.creation_outbox").query(Long.class).single() == 0);
    }
}
