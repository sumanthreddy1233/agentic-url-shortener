package dev.sdlc.urlshortener;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("infra")
@EnableScheduling
class LinkEvents {
    record Event(UUID eventId, String code, Instant occurredAt) {}

    private final ArrayBlockingQueue<Event> pending = new ArrayBlockingQueue<>(4096);
    private final KafkaTemplate<String, String> kafka;
    private final JdbcClient db;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Counter drops;

    LinkEvents(KafkaTemplate<String, String> kafka, JdbcClient db, ObjectMapper mapper,
               Clock clock, MeterRegistry registry) {
        this.kafka = kafka;
        this.db = db;
        this.mapper = mapper;
        this.clock = clock;
        this.drops = registry.counter("url.click.dropped");
    }

    @Bean
    NewTopic created() {
        return TopicBuilder.name("url.created.v1").partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic clicked() {
        return TopicBuilder.name("url.clicked.v1").partitions(1).replicas(1).build();
    }

    @EventListener
    public void enqueue(LinkController.Click click) {
        if (!pending.offer(new Event(UUID.randomUUID(), click.code(), clock.instant()))) drops.increment();
    }

    @Scheduled(fixedDelay = 100)
    public void sendClicks() {
        for (int i = 0; i < 256; i++) {
            Event event = pending.poll();
            if (event == null) return;
            try {
                kafka.send("url.clicked.v1", event.code(), mapper.writeValueAsString(event))
                        .whenComplete((result, error) -> {
                            if (error != null) drops.increment();
                        });
            } catch (Exception failed) {
                drops.increment();
            }
        }
    }

    @Scheduled(fixedDelay = 500)
    @Transactional(rollbackFor = Exception.class)
    public void relayCreations() throws Exception {
        var events = db.sql("""
                SELECT * FROM shortener.creation_outbox ORDER BY created_at LIMIT 20 FOR UPDATE SKIP LOCKED
                """).query((rs, row) -> new Event(rs.getObject("event_id", UUID.class),
                        rs.getString("code"), rs.getTimestamp("created_at").toInstant())).list();
        for (var event : events) {
            kafka.send("url.created.v1", event.code(), mapper.writeValueAsString(event)).get();
            db.sql("DELETE FROM shortener.creation_outbox WHERE event_id=?").param(event.eventId()).update();
        }
    }
}
