package dev.sdlc.urlshortener;

class LinkException extends RuntimeException {
    enum Reason { INVALID, CONFLICT, MISSING, EXPIRED, EXHAUSTED }

    final Reason reason;

    LinkException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }
}
