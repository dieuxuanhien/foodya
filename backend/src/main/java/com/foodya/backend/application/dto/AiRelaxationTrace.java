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
        boolean exhausted
) {

    public AiRelaxationTrace {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    public static AiRelaxationTrace none() {
        return new AiRelaxationTrace(List.of(), false);
    }
}
