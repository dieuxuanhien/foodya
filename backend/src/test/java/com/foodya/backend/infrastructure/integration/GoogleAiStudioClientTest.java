package com.foodya.backend.infrastructure.integration;

import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the wire contract of the Gemini embedContent request: the task field is `taskType`,
 * and document/query embeddings carry distinct, provider-supported values.
 */
class GoogleAiStudioClientTest {

    @Test
    void embeddingPayloadNamesTheTaskTypeField() {
        Map<String, Object> payload = GoogleAiStudioClient.buildEmbeddingPayload(
                "phở bò", AiEmbeddingTaskType.QUERY);

        assertThat(payload).containsKey("taskType");
        assertThat(payload.get("taskType")).isEqualTo("RETRIEVAL_QUERY");
        assertThat(payload.get("model")).isEqualTo("models/gemini-embedding-001");
    }

    @Test
    void documentAndQueryEmbeddingsUseDistinctProviderTaskTypes() {
        assertThat(GoogleAiStudioClient.toProviderTaskType(AiEmbeddingTaskType.DOCUMENT))
                .isEqualTo("RETRIEVAL_DOCUMENT");
        assertThat(GoogleAiStudioClient.toProviderTaskType(AiEmbeddingTaskType.QUERY))
                .isEqualTo("RETRIEVAL_QUERY");
    }
}
