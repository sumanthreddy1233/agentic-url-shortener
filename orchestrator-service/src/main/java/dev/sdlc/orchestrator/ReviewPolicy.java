package dev.sdlc.orchestrator;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

final class ReviewPolicy {
    static final String VERSION = "draft-v1";

    record Review(UUID id, UUID workflowId, int version, Stage stage, String digest,
                  String policyVersion, Instant expiresAt, String status, String reviewer,
                  String reason, Instant decidedAt) {}

    static boolean requiresReview(Stage stage) {
        return stage == Stage.ARCHITECTURE || stage == Stage.SUMMARY;
    }

    static String digest(Workflow workflow, Stage gate) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            add(hash, VERSION, workflow.id(), workflow.version(), workflow.provider(), gate,
                    workflow.requirement(), workflow.answer());
            for (var task : workflow.tasks()) {
                add(hash, task.stage(), task.requires(), task.attempt(), task.state(), task.output());
                if (task.instruction() != null || task.reusedFrom() != null) {
                    add(hash, task.instruction(), task.reusedFrom());
                }
            }
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void add(MessageDigest hash, Object... values) {
        for (Object value : values) {
            String text = value == null ? "-" : "+" + value;
            hash.update((text.length() + ":" + text).getBytes(StandardCharsets.UTF_8));
        }
    }
}
