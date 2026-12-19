package dev.sdlc.urlshortener;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.web.server.ResponseStatusException;

class LinkCacheTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
    private final LinkCache cache = new LinkCache(redis, new ObjectMapper().findAndRegisterModules(), clock);

    @Test
    void ttlNeverExceedsRemainingLife() {
        ValueOperations<String, String> values = mock();
        when(redis.opsForValue()).thenReturn(values);
        cache.put(link(3));
        cache.put(link(900));
        cache.put(link(0));
        verify(values).set(eq("link:abc"), anyString(), eq(Duration.ofSeconds(3)));
        verify(values).set(eq("link:abc"), anyString(), eq(Duration.ofMinutes(5)));
        verifyNoMoreInteractions(values);
    }

    @Test
    void warmCacheDoesNotOpenDatabaseTransaction() {
        var transactions = mock(org.springframework.transaction.support.TransactionTemplate.class);
        var warm = mock(LinkCache.class);
        when(warm.get("abc")).thenReturn(java.util.Optional.of(link(60)));
        var repository = new PostgresLinkRepository(mock(), warm, transactions);
        assertThat(repository.lookup("abc")).contains(link(60));
        verifyNoInteractions(transactions);
    }

    @Test
    void readsFailOpenButRevocationFailsClosed() {
        var outage = new RedisConnectionFailureException("offline");
        when(redis.opsForValue()).thenThrow(outage);
        when(redis.delete("link:abc")).thenThrow(outage);
        assertThat(cache.get("abc")).isEmpty();
        assertThatCode(() -> cache.put(link(60))).doesNotThrowAnyException();
        assertThatThrownBy(() -> cache.evict("abc")).isInstanceOf(ResponseStatusException.class);
    }

    private ShortLink link(long seconds) {
        return new ShortLink("abc", URI.create("https://example.org"), clock.instant(),
                clock.instant().plusSeconds(seconds), true);
    }
}
