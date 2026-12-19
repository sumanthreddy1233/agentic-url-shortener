package dev.sdlc.urlshortener;

import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class LinkServiceTest {
    private static final String URL = "https://example.org";
    private final LinkRepository links = new InMemoryLinkRepository();
    private final Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    @Test
    void retriesGeneratedCollisionsAndStopsAtBudget() {
        var sequence = new ArrayDeque<>(List.of("first", "first", "second"));
        var service = new LinkService(links, sequence::remove, clock);
        assertEquals("first", service.create(URL, null, null).shortCode());
        assertEquals("second", service.create(URL, null, null).shortCode());
        var calls = new AtomicInteger();
        var stuck = new LinkService(links, () -> {
            calls.incrementAndGet();
            return "first";
        }, clock);
        var error = assertThrows(LinkException.class, () -> stuck.create(URL, null, null));
        assertEquals(LinkException.Reason.EXHAUSTED, error.reason);
        assertEquals(5, calls.get());
    }

    @Test
    void expiresAtExactBoundary() {
        var service = new LinkService(links, () -> "code", clock);
        service.create(URL, null, Instant.EPOCH.plusSeconds(1));
        assertEquals(URL, service.resolve("code").toString());
        var later = new LinkService(links, () -> "code", Clock.offset(clock, Duration.ofSeconds(1)));
        var error = assertThrows(LinkException.class, () -> later.resolve("code"));
        assertEquals(LinkException.Reason.EXPIRED, error.reason);
    }

    @Test
    void onlyOneConcurrentCreatorCanClaimAlias() throws Exception {
        var service = new LinkService(links, () -> "unused", clock);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = IntStream.range(0, 32).mapToObj(i -> pool.submit(() -> {
                try {
                    service.create(URL + "/" + i, "shared", null);
                    return 1;
                } catch (LinkException failure) {
                    assertEquals(LinkException.Reason.CONFLICT, failure.reason);
                    return 0;
                }
            })).toList();
            int successes = 0;
            for (var result : results) successes += result.get();
            assertEquals(1, successes);
        }
    }
}
