package dev.sdlc.urlshortener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Component
@Profile("infra")
class LinkCache {
    private static final Duration MAX_TTL = Duration.ofMinutes(5);
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final Clock clock;

    LinkCache(StringRedisTemplate redis, ObjectMapper mapper, Clock clock) {
        this.redis = redis;
        this.mapper = mapper;
        this.clock = clock;
    }

    Optional<ShortLink> get(String code) {
        try {
            String value = redis.opsForValue().get("link:" + code);
            if (value == null) return Optional.empty();
            return Optional.ofNullable(mapper.readValue(value, ShortLink.class))
                    .filter(link -> code.equals(link.shortCode()) && link.originalUrl() != null);
        } catch (DataAccessException | JsonProcessingException failure) {
            return Optional.empty();
        }
    }

    void put(ShortLink link) {
        Duration remaining = link.expiresAt() == null ? MAX_TTL : Duration.between(clock.instant(), link.expiresAt());
        if (remaining.compareTo(Duration.ofMillis(1)) < 0) return;
        Duration ttl = remaining.compareTo(MAX_TTL) < 0 ? remaining : MAX_TTL;
        try {
            redis.opsForValue().set("link:" + link.shortCode(), mapper.writeValueAsString(link), ttl);
        } catch (DataAccessException | JsonProcessingException unavailable) {
            // Resolution can proceed with the committed database record.
        }
    }

    void evict(String code) {
        try {
            redis.delete("link:" + code);
        } catch (DataAccessException unavailable) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Unable to invalidate link cache");
        }
    }
}
