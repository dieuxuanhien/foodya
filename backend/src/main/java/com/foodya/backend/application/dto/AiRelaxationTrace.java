package com.foodya.backend.application.dto;

import java.util.List;

/**
 * How the empty-result relaxation ladder behaved for one retrieval. {@code steps} names the
 * constraints that were dropped, in the order they were dropped; an empty list means the
 * strict query matched. {@code exhausted} means every relaxable constraint was dropped and
 * the result is still empty — the caller must not invoke the model and must answer with the
 * deterministic no-match response.
 */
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
