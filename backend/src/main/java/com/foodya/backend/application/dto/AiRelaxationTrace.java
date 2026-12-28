package com.foodya.backend.application.dto;

import java.util.List;

/** Records any relaxation and the requested constraints. Exhausted means no valid match. */
public record AiRelaxationTrace(
        List<String> steps,
        boolean exhausted,
        List<String> statedConstraints
) {

    public AiRelaxationTrace {
        steps = steps == null ? List.of() : List.copyOf(steps);
        statedConstraints = statedConstraints == null ? List.of() : List.copyOf(statedConstraints);
    }

    /** Retains the two-argument shape for callers that do not track the stated constraints. */
    public AiRelaxationTrace(List<String> steps, boolean exhausted) {
        this(steps, exhausted, List.of());
    }

    public static AiRelaxationTrace none() {
        return new AiRelaxationTrace(List.of(), false, List.of());
    }
}
