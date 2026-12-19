package dev.sdlc.urlshortener;

import static org.assertj.core.api.Assertions.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.GenericContainer;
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
    @Autowired LinkRepository repository;

    @Test
    void expiredDestinationIsRejectedOnBothWarmAndColdReads() {
        var instant = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var expiry = instant.plusSeconds(120);
        var initial = new LinkService(repository, () -> "ttl", java.time.Clock.fixed(instant, java.time.ZoneOffset.UTC));
        var link = initial.create("https://example.org/temporary", "ttl", expiry);
        assertThat(initial.resolve("ttl")).isEqualTo(link.originalUrl());
        assertThat(cache.get("ttl")).isPresent();
        var later = new LinkService(repository, () -> "ttl", java.time.Clock.fixed(expiry, java.time.ZoneOffset.UTC));
        assertThatThrownBy(() -> later.resolve("ttl")).isInstanceOfSatisfying(LinkException.class,
                error -> assertThat(error.reason).isEqualTo(LinkException.Reason.EXPIRED));
        cache.evict("ttl");
        assertThatThrownBy(() -> later.resolve("ttl")).isInstanceOfSatisfying(LinkException.class,
                error -> assertThat(error.reason).isEqualTo(LinkException.Reason.EXPIRED));
    }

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
