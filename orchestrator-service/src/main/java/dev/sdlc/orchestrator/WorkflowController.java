package dev.sdlc.orchestrator;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/workflows")
class WorkflowController {
    record Request(String requirement) {}
    record Answer(String answer) {}

    private final WorkflowStore store;
    private final EngineeringAgents agents;

    WorkflowController(WorkflowStore store, EngineeringAgents agents) {
        this.store = store;
        this.agents = agents;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    Workflow create(@RequestBody Request request) {
        return store.read(store.create(validate(request.requirement()), agents.provider()));
    }

    @GetMapping("/{id}")
    Workflow read(@PathVariable UUID id) {
        return store.read(id);
    }

    @GetMapping("/{id}/graph")
    List<Workflow.Task> graph(@PathVariable UUID id) {
        return store.read(id).tasks();
    }

    @PostMapping("/{id}/clarifications")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Workflow clarify(@PathVariable UUID id, @RequestBody Answer request) {
        store.clarify(id, validate(request.answer()));
        return store.read(id);
    }

    private String validate(String value) {
        if (value == null || value.isBlank() || value.length() > 4000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected 1 to 4000 characters");
        }
        return value.strip();
    }
}
