package com.foodya.backend.application.dto;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AiRetrievalTraceTest {

    @Test
    void serialisesCandidatesScoresChoicesFallbackTokensAndLatency() {
        UUID requestId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        String json = new AiRetrievalTrace(
                requestId,
                List.of(new AiRetrievalCandidate(first, 42.0), new AiRetrievalCandidate(second, 17.0)),
                List.of(first),
                true,
                120,
                18,
                850L, 100L,
                List.of("radius")).toJson();

        assertThat(json)
                .contains("\"request_id\":\"" + requestId + "\"")
                .contains("{\"menu_item_id\":\"" + first + "\",\"score\":42.0}")
                .contains("\"chosen_ids\":[\"" + first + "\"]")
                .contains("\"fallback_fired\":true")
                .contains("\"prompt_tokens\":120")
                .contains("\"completion_tokens\":18")
                .contains("\"latency_ms\":850");
    }
}
