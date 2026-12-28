package com.foodya.backend.infrastructure.adapter.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.AiDraftRequest;
import com.foodya.backend.application.dto.AiDraftResult;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.infrastructure.integration.GoogleAiStudioClient;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiDraftAdapterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GoogleAiStudioClient client = mock(GoogleAiStudioClient.class);
    private final AiDraftAdapter adapter = new AiDraftAdapter(client, objectMapper);

    private final UUID menuItemId = UUID.randomUUID();

    @Test
    void userContentCarriesCandidateRowsWithExplicitIdentifiers() throws Exception {
        AiDraftRequest request = request();

        JsonNode content = objectMapper.readTree(adapter.buildUserContent(request));

        assertThat(content.path("user_request").asText()).isEqualTo("pho for lunch");
        assertThat(content.path("candidates")).hasSize(1);
        JsonNode row = content.path("candidates").get(0);
        assertThat(row.path("menu_item_id").asText()).isEqualTo(menuItemId.toString());
        assertThat(row.path("name").asText()).isEqualTo("Phở Bò");
        assertThat(row.path("price").decimalValue()).isEqualByComparingTo("65000");
    }

    @Test
    void systemInstructionIsForwardedSeparatelyFromUserContent() {
        when(client.generateRecommendationDraft(anyString(), anyString())).thenReturn("{}");

        adapter.generateRecommendationDraft(request());

        verify(client).generateRecommendationDraft(
                AiDraftAdapterTestSystem.INSTRUCTION, adapter.buildUserContent(request()));
    }

    @Test
    void parsesSchemaConstrainedRecommendationsAnswerAndUsage() {
        String providerResponse = """
                {
                  "candidates": [{"content": {"parts": [{"text":
                    "{\\"recommendations\\":[{\\"menu_item_id\\":\\"%s\\",\\"reason\\":\\"warm bowl\\"}],\\"answer\\":\\"Thử phở bò nhé\\"}"
                  }]}}],
                  "usageMetadata": {"promptTokenCount": 120, "candidatesTokenCount": 18}
                }
                """.formatted(menuItemId);

        AiDraftResult result = adapter.parse(providerResponse);

        assertThat(result.recommendations()).hasSize(1);
        assertThat(result.recommendations().get(0).menuItemId()).isEqualTo(menuItemId.toString());
        assertThat(result.recommendations().get(0).reason()).isEqualTo("warm bowl");
        assertThat(result.answer()).isEqualTo("Thử phở bò nhé");
        assertThat(result.promptTokens()).isEqualTo(120);
        assertThat(result.completionTokens()).isEqualTo(18);
    }

    @Test
    void malformedModelJsonYieldsAnEmptyDraftButKeepsUsage() {
        String providerResponse = """
                {
                  "candidates": [{"content": {"parts": [{"text": "not json at all"}]}}],
                  "usageMetadata": {"promptTokenCount": 9, "candidatesTokenCount": 3}
                }
                """;

        AiDraftResult result = adapter.parse(providerResponse);

        assertThat(result.recommendations()).isEmpty();
        assertThat(result.answer()).isNull();
        assertThat(result.promptTokens()).isEqualTo(9);
    }

    @Test
    void blankProviderResponseYieldsAnEmptyDraft() {
        AiDraftResult result = adapter.parse("   ");

        assertThat(result.recommendations()).isEmpty();
        assertThat(result.answer()).isNull();
    }

    @Test
    void candidateRowsCarryPositiveAllergenDataAndUnknownForMissingData() throws Exception {
        AiRecommendationItemView withData = new AiRecommendationItemView(
                menuItemId, "Phở Bò", UUID.randomUUID(), "Quán Phở Sài Gòn",
                new BigDecimal("65000"), new BigDecimal("2.00"), new BigDecimal("4.50"),
                "nearby", List.of("peanut", "gluten"), "https://cdn.foodya.test/pho-bo.jpg");
        AiRecommendationItemView withoutData = new AiRecommendationItemView(
                UUID.randomUUID(), "Mystery Dish", UUID.randomUUID(), "Quán Phở Sài Gòn",
                new BigDecimal("30000"), new BigDecimal("2.00"), new BigDecimal("4.50"),
                "nearby");
        AiDraftRequest request = new AiDraftRequest(
                "grounding rules", "pho for lunch", "none", "not available",
                new BigDecimal("15"), List.of(withData, withoutData));

        JsonNode content = objectMapper.readTree(adapter.buildUserContent(request));

        JsonNode first = content.path("candidates").get(0).path("allergens");
        assertThat(first).hasSize(2);
        assertThat(first.get(0).asText()).isEqualTo("peanut");
        assertThat(first.get(1).asText()).isEqualTo("gluten");
        // Missing allergen data is sent explicitly as unknown, never as an empty safe list.
        JsonNode second = content.path("candidates").get(1).path("allergens");
        assertThat(second).hasSize(1);
        assertThat(second.get(0).asText()).isEqualTo("unknown");
    }

    private AiDraftRequest request() {
        AiRecommendationItemView item = new AiRecommendationItemView(
                menuItemId,
                "Phở Bò",
                UUID.randomUUID(),
                "Quán Phở Sài Gòn",
                new BigDecimal("65000"),
                new BigDecimal("2.00"),
                new BigDecimal("4.50"),
                "nearby",
                "https://cdn.foodya.test/pho-bo.jpg");
        return new AiDraftRequest(
                AiDraftAdapterTestSystem.INSTRUCTION,
                "pho for lunch",
                "none",
                "not available",
                new BigDecimal("15"),
                List.of(item));
    }

    /**
     * The adapter must not rewrite the instruction; the grounding rules are asserted where they
     * are authored (AiGenerationServiceTest). This constant only makes the forwarding explicit.
     */
    private static final class AiDraftAdapterTestSystem {
        static final String INSTRUCTION = "grounding rules";
    }
}
