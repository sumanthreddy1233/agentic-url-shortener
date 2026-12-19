package dev.sdlc.orchestrator;

import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workflows/{id}")
class PlanController {
    private final PlanRevisions plans;
    private final WorkflowStore store;

    PlanController(PlanRevisions plans, WorkflowStore store) {
        this.plans = plans;
        this.store = store;
    }

    @GetMapping("/plans")
    List<PlanRevisions.Plan> history(@PathVariable UUID id) {
        return plans.plans(id);
    }

    @GetMapping("/plans/{version}/graph")
    List<Workflow.Task> graph(@PathVariable UUID id, @PathVariable int version) {
        return store.tasks(id, version);
    }

    @PostMapping("/replan")
    Workflow replan(@PathVariable UUID id, @RequestBody PlanRevisions.Change change, Principal principal) {
        return plans.replan(id, change, principal.getName());
    }

    @PostMapping("/rollback")
    Workflow rollback(@PathVariable UUID id, @RequestBody PlanRevisions.Rollback request, Principal principal) {
        return plans.rollback(id, request, principal.getName());
    }
}
