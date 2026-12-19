package dev.sdlc.urlshortener;

import java.util.Optional;

interface LinkRepository {
    // Insert atomically. Even a deactivated code remains reserved.
    boolean insert(ShortLink link);
    Optional<ShortLink> find(String code);
    default Optional<ShortLink> lookup(String code) {
        return find(code);
    }
    boolean deactivate(String code);
}
