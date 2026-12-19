package dev.sdlc.orchestrator;

import java.util.*;

enum Stage {
    REQUIREMENTS("Extract measurable criteria. Ask one specific question if scope is unclear."),
    REPOSITORY("Identify affected modules, classes and data paths from the local inventory.", REQUIREMENTS),
    RISK("Identify failure modes and change controls.", REQUIREMENTS),
    ARCHITECTURE("Propose contracts and trade-offs using both risk and impact reports.", REPOSITORY, RISK),
    PLAN("Decompose the design into implementation, test and documentation tasks with acceptance criteria.", ARCHITECTURE),
    IMPLEMENTATION("Propose a reviewable source diff. Do not claim it was applied.", PLAN),
    TESTS("Draft regression tests and expected observations.", PLAN),
    DOCUMENTATION("Draft API examples and operational notes.", PLAN),
    VALIDATION("Review the three drafts for inconsistencies. Tests have not run.", IMPLEMENTATION, TESTS, DOCUMENTATION),
    SUMMARY("Summarize evidence, rationale, limitations and remaining checks. Release is blocked.", VALIDATION);

    final String instruction;
    final List<Stage> requires;

    Stage(String instruction, Stage... requires) {
        this.instruction = instruction;
        this.requires = List.of(requires);
    }

    record Node(Stage stage, List<Stage> requires) {}

    static List<Node> graph() {
        return validate(Arrays.stream(values()).map(s -> new Node(s, s.requires)).toList());
    }

    static List<Node> validate(List<Node> nodes) {
        Map<Stage, Set<Stage>> remaining = new EnumMap<>(Stage.class);
        for (Node node : nodes) {
            Set<Stage> deps = Set.copyOf(node.requires);
            if (remaining.put(node.stage, deps) != null || deps.size() != node.requires.size()
                    || !deps.containsAll(node.stage.requires)) {
                throw new IllegalArgumentException("Duplicate node or edge, or missing prerequisite");
            }
        }
        if (remaining.size() != values().length) throw new IllegalArgumentException("Incomplete graph");
        Set<Stage> done = EnumSet.noneOf(Stage.class);
        while (!remaining.isEmpty()) {
            if (!remaining.entrySet().removeIf(entry -> done.containsAll(entry.getValue()) && done.add(entry.getKey()))) {
                throw new IllegalArgumentException("Cyclic plan");
            }
        }
        return List.copyOf(nodes);
    }
}
