package dev.sdlc.urlshortener;

import static dev.sdlc.urlshortener.LinkException.Reason.*;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
class LinkService {
    private static final Set<String> RESERVED = Set.of("api", "actuator", "error");
    private static final Pattern ALIAS = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final int MAX_ATTEMPTS = 5;
    private final LinkRepository links;
    private final CodeGenerator codes;
    private final Clock clock;

    LinkService(LinkRepository links, CodeGenerator codes, Clock clock) {
        this.links = links;
        this.codes = codes;
        this.clock = clock;
    }

    ShortLink create(String originalUrl, String customAlias, Instant expiresAt) {
        URI destination = validateDestination(originalUrl);
        Instant now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new LinkException(INVALID, "Expiration must be in the future.");
        }
        if (customAlias != null && (!ALIAS.matcher(customAlias).matches() || reserved(customAlias))) {
            throw new LinkException(INVALID, "Use a non-reserved alias of 1 to 64 letters, digits, underscores or hyphens.");
        }
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String code = customAlias == null ? codes.next() : customAlias;
            if (reserved(code)) continue;
            var link = new ShortLink(code, destination, now, expiresAt, true);
            if (links.insert(link)) return link;
            if (customAlias != null) throw new LinkException(CONFLICT, "Alias is already taken.");
        }
        throw new LinkException(EXHAUSTED, "Unable to allocate a code. Try again later.");
    }

    ShortLink metadata(String code) {
        return links.find(code).orElseThrow(LinkService::missing);
    }

    URI resolve(String code) {
        var link = links.lookup(code).orElseThrow(LinkService::missing);
        if (!link.active()) throw missing();
        if (link.expiresAt() != null && !clock.instant().isBefore(link.expiresAt())) {
            throw new LinkException(EXPIRED, "Link has expired.");
        }
        return link.originalUrl();
    }

    void deactivate(String code) {
        if (!links.deactivate(code)) throw missing();
    }

    private static LinkException missing() {
        return new LinkException(MISSING, "Link not found.");
    }

    private static boolean reserved(String alias) {
        return RESERVED.contains(alias.toLowerCase(Locale.ROOT));
    }

    private static URI validateDestination(String input) {
        if (input != null && input.length() <= 4096) {
            try {
                URI uri = new URI(input);
                if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                        && uri.getHost() != null && uri.getRawUserInfo() == null
                        && uri.getPort() != 0 && uri.getPort() <= 65535) {
                    return uri;
                }
            } catch (URISyntaxException ignored) {
                // Avoid echoing potentially sensitive URLs in error responses.
            }
        }
        throw new LinkException(INVALID, "Provide an HTTP or HTTPS URL with a host and no credentials (max 4096 characters).");
    }
}
