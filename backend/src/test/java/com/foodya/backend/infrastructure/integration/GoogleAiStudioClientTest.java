package com.foodya.backend.infrastructure.integration;

import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import org.junit.jupiter.api.Test;

import java.util.List;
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

    @Test
    void generationPayloadCarriesTheSystemInstructionInItsOwnField() {
        Map<String, Object> payload = GoogleAiStudioClient.buildGenerationPayload(
                "never invent dishes", "{\"candidates\":[]}");

        @SuppressWarnings("unchecked")
        Map<String, Object> systemInstruction = (Map<String, Object>) payload.get("systemInstruction");
        Object[] systemParts = (Object[]) systemInstruction.get("parts");
        assertThat(systemParts).hasSize(1);
        assertThat(((Map<?, ?>) systemParts[0]).get("text")).isEqualTo("never invent dishes");

        Object[] contents = (Object[]) payload.get("contents");
        assertThat(contents).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> content = (Map<String, Object>) contents[0];
        assertThat(content.get("role")).isEqualTo("user");
        Object[] userParts = (Object[]) content.get("parts");
        assertThat(userParts).hasSize(1);
        assertThat(((Map<?, ?>) userParts[0]).get("text")).isEqualTo("{\"candidates\":[]}");
    }

    @Test
    @SuppressWarnings("unchecked")
    void generationPayloadConstrainsOutputToTheRecommendationSchemaAtLowTemperature() {
        Map<String, Object> payload = GoogleAiStudioClient.buildGenerationPayload("rules", "content");
        Map<String, Object> config = (Map<String, Object>) payload.get("generationConfig");

        assertThat(config.get("temperature")).isEqualTo(0.2);
        assertThat(config.get("responseMimeType")).isEqualTo("application/json");
        assertThat(config.get("maxOutputTokens")).isEqualTo(512);

        Map<String, Object> schema = (Map<String, Object>) config.get("responseSchema");
        assertThat(schema.get("type")).isEqualTo("OBJECT");
        assertThat(schema.get("required"))
                .isEqualTo(List.of("recommendations", "answer"));

        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        Map<String, Object> recommendations = (Map<String, Object>) properties.get("recommendations");
        assertThat(recommendations.get("type")).isEqualTo("ARRAY");
        Map<String, Object> item = (Map<String, Object>) recommendations.get("items");
        Map<String, Object> itemProperties = (Map<String, Object>) item.get("properties");
        assertThat(itemProperties).containsOnlyKeys("menu_item_id", "reason");
        assertThat(item.get("required")).isEqualTo(List.of("menu_item_id", "reason"));
    }
}
