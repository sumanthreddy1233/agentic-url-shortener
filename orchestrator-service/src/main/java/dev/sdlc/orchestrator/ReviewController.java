package dev.sdlc.orchestrator;

import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ReviewController {
    record Decision(String digest, String reason) {}
    private final WorkflowStore store;

    ReviewController(WorkflowStore store) {
        this.store = store;
    }

    @GetMapping("/workflows/{id}/approvals")
    List<ReviewPolicy.Review> reviews(@PathVariable UUID id) {
        return store.reviews(id);
    }

    @PostMapping("/workflows/{id}/renew")
    ReviewPolicy.Review renew(@PathVariable UUID id, Principal engineer) {
        return store.renew(id, engineer.getName());
    }

    @PostMapping("/approvals/{id}/approve")
    Workflow approve(@PathVariable UUID id, @RequestBody Decision decision, Principal reviewer) {
        return store.decide(id, decision.digest(), decision.reason(), reviewer.getName(), true);
    }

    @PostMapping("/approvals/{id}/reject")
    Workflow reject(@PathVariable UUID id, @RequestBody Decision decision, Principal reviewer) {
        return store.decide(id, decision.digest(), decision.reason(), reviewer.getName(), false);
    }
}
