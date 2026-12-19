package dev.sdlc.urlshortener;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Repository;

@Repository
@org.springframework.context.annotation.Profile("!infra")
class InMemoryLinkRepository implements LinkRepository {
    private final ConcurrentMap<String, ShortLink> links = new ConcurrentHashMap<>();

    @Override
    public boolean insert(ShortLink link) {
        return links.putIfAbsent(link.shortCode(), link) == null;
    }

    @Override
    public Optional<ShortLink> find(String code) {
        return Optional.ofNullable(links.get(code));
    }

    @Override
    public boolean deactivate(String code) {
        return links.computeIfPresent(code, (key, link) -> link.deactivate()) != null;
    }
}
