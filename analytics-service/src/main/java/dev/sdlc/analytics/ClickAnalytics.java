package dev.sdlc.analytics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("infra")
class ClickAnalytics {
    record Click(UUID eventId, String code, Instant occurredAt) {}
    record Stats(String code, long clicks, Instant lastClick) {}

    private final JdbcClient db;
    private final ObjectMapper mapper;

    ClickAnalytics(JdbcClient db, ObjectMapper mapper) {
        this.db = db;
        this.mapper = mapper;
    }

    @KafkaListener(topics = "url.clicked.v1")
    @Transactional
    public void consume(String payload) throws JsonProcessingException {
        Click event = mapper.readValue(payload, Click.class);
        if (event == null || event.eventId() == null || event.occurredAt() == null
                || event.code() == null || !event.code().matches("[a-zA-Z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Malformed click event");
        }
        int inserted = db.sql("INSERT INTO analytics.receipts(event_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(event.eventId()).update();
        if (inserted == 0) return;
        db.sql("""
                INSERT INTO analytics.totals(code, clicks, last_click) VALUES (?, 1, ?)
                ON CONFLICT (code) DO UPDATE SET clicks = totals.clicks + 1,
                    last_click = greatest(totals.last_click, excluded.last_click)
                """).params(event.code(), Timestamp.from(event.occurredAt())).update();
    }

    @GetMapping("/api/v1/urls/{code}/analytics")
    Stats stats(@PathVariable String code) {
        return db.sql("SELECT clicks, last_click FROM analytics.totals WHERE code=?").param(code)
                .query((rs, row) -> new Stats(code, rs.getLong(1), rs.getTimestamp(2).toInstant()))
                .optional().orElse(new Stats(code, 0, null));
    }
}
