package dev.sdlc.urlshortener;

import java.net.URI;
import java.time.Instant;

public record ShortLink(String shortCode, URI originalUrl, Instant createdAt, Instant expiresAt, boolean active) {
    ShortLink deactivate() {
        return new ShortLink(shortCode, originalUrl, createdAt, expiresAt, false);
    }
}
