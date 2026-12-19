package dev.sdlc.orchestrator;

import java.io.IOException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

enum Failure {
    TRANSIENT(3), INVALID_OUTPUT(2), PERMANENT(0);

    final int retries;

    Failure(int retries) {
        this.retries = retries;
    }

    static Failure classify(Exception failure) {
        if (failure instanceof TransientAiException || failure instanceof ResourceAccessException
                || failure instanceof IOException) return TRANSIENT;
        if (failure instanceof IllegalArgumentException) return INVALID_OUTPUT;
        return PERMANENT;
    }
}
