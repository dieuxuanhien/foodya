package com.foodya.backend.application.dto;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Per-answer retrieval trace. It records which candidates retrieval produced (with their
 * deterministic scores), which identifiers were actually returned, whether the deterministic
 * fallback fired, token usage, pre-save processing time and generation latency. Only identifiers and numbers are
 * serialised, so no user or model text reaches the persisted trace.
 */
public record AiRetrievalTrace(
        UUID requestId,
        List<AiRetrievalCandidate> candidates,
        List<UUID> chosenIds,
        boolean fallbackFired,
        int promptTokens,
        int completionTokens,
        long latencyMillis,
        long generationMillis,
        List<String> relaxedConstraints
) {

    public AiRetrievalTrace {
        relaxedConstraints = relaxedConstraints == null ? List.of() : List.copyOf(relaxedConstraints);
    }

    public String toJson() {
        String candidateJson = candidates.stream()
                .map(candidate -> "{\"menu_item_id\":\"" + candidate.menuItemId()
                        + "\",\"score\":" + candidate.score() + "}")
                .collect(Collectors.joining(",", "[", "]"));
        String chosenJson = chosenIds.stream()
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(",", "[", "]"));
        return "{\"request_id\":\"" + requestId + "\""
                + ",\"candidates\":" + candidateJson
                + ",\"chosen_ids\":" + chosenJson
                + ",\"fallback_fired\":" + fallbackFired
                + ",\"prompt_tokens\":" + promptTokens
                + ",\"completion_tokens\":" + completionTokens
                + ",\"latency_ms\":" + latencyMillis
                + ",\"generation_ms\":" + generationMillis
                + ",\"relaxed_constraints\":" + relaxedConstraints.stream()
                        .map(step -> "\"" + step + "\"")
                        .collect(Collectors.joining(",", "[", "]"))
                + "}";
    }
}
