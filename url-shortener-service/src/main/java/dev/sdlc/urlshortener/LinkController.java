package dev.sdlc.urlshortener;

import java.net.URI;
import java.time.Instant;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
class LinkController {
    private final LinkService service;

    LinkController(LinkService service) {
        this.service = service;
    }

    record CreateLink(String originalUrl, String customAlias, Instant expiresAt) {}

    @PostMapping("/api/v1/urls")
    ResponseEntity<ShortLink> create(@RequestBody CreateLink request) {
        var link = service.create(request.originalUrl(), request.customAlias(), request.expiresAt());
        return ResponseEntity.created(URI.create("/api/v1/urls/" + link.shortCode())).body(link);
    }

    @GetMapping("/api/v1/urls/{code}")
    ShortLink metadata(@PathVariable String code) {
        return service.metadata(code);
    }

    @DeleteMapping("/api/v1/urls/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivate(@PathVariable String code) {
        service.deactivate(code);
    }

    @GetMapping("/{code:[a-zA-Z0-9_-]+}")
    ResponseEntity<Void> redirect(@PathVariable String code) {
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                .location(service.resolve(code)).build();
    }
}
