package com.foodya.backend.infrastructure.integration;

import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.infrastructure.config.ApiSecretsProvider;
import com.foodya.backend.application.constants.IntegrationKeyCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Component
public class GoogleAiStudioClient {

    private static final String GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com";
        private static final String GENERATION_MODEL = "gemini-2.5-flash";
        private static final String EMBEDDING_MODEL = "gemini-embedding-001";
    // batchEmbedContents accepts at most 100 requests per call.
    private static final int EMBED_BATCH_SIZE = 100;
    // Bounded in-flight batch requests; never one provider call per item in sequence.
    private static final int EMBED_MAX_IN_FLIGHT = 4;
    private static final long EMBED_BATCH_TIMEOUT_SECONDS = 60;

    private final RestClient restClient;
    private final ApiSecretsProvider apiSecretsProvider;
        private final ObjectMapper objectMapper;

        public GoogleAiStudioClient(ApiSecretsProvider apiSecretsProvider,
                                                                 ObjectMapper objectMapper) {
        this.apiSecretsProvider = apiSecretsProvider;
                this.objectMapper = objectMapper;
        this.restClient = RestClient.builder().baseUrl(GEMINI_ENDPOINT).build();
    }

    public String generateRecommendationDraft(String prompt) {
        String apiKey = apiSecretsProvider.get(IntegrationKeyCatalog.GOOGLE_AI_STUDIO_API_KEY)
                .orElseThrow(() -> new IllegalStateException("Missing Google AI Studio API key"));

        Map<String, Object> payload = Map.of(
                "contents", new Object[]{Map.of("parts", new Object[]{Map.of("text", prompt)})}
        );

        return restClient.post()
                .uri(uriBuilder -> uriBuilder
                        .path("/v1beta/models/" + GENERATION_MODEL + ":generateContent")
                        .queryParam("key", apiKey)
                        .build())
                .body(Objects.requireNonNull(payload))
                .retrieve()
                .body(String.class);
    }

        public List<Double> embedText(String text, AiEmbeddingTaskType taskType) {
                String apiKey = apiSecretsProvider.get(IntegrationKeyCatalog.GOOGLE_AI_STUDIO_API_KEY)
                                .orElseThrow(() -> new IllegalStateException("Missing Google AI Studio API key"));

                // Gemini embedContent: the field is `taskType`; allowed retrieval values are
                // RETRIEVAL_QUERY (the search text) and RETRIEVAL_DOCUMENT (the indexed text).
                Map<String, Object> payload = buildEmbeddingPayload(text, taskType);

                String raw = restClient.post()
                                .uri(uriBuilder -> uriBuilder
                                                .path("/v1beta/models/" + EMBEDDING_MODEL + ":embedContent")
                                                .queryParam("key", apiKey)
                                                .build())
                                .body(Objects.requireNonNull(payload))
                                .retrieve()
                                .body(String.class);

                if (raw == null || raw.isBlank()) {
                        return List.of();
                }

                try {
                        JsonNode values = objectMapper.readTree(raw).path("embedding").path("values");
                        if (!values.isArray() || values.isEmpty()) {
                                return List.of();
                        }
                        List<Double> result = new ArrayList<>(values.size());
                        for (JsonNode node : values) {
                                result.add(node.asDouble());
                        }
                        return result;
                } catch (Exception ex) {
                        return List.of();
                }
        }

        static Map<String, Object> buildEmbeddingPayload(String text, AiEmbeddingTaskType taskType) {
                return Map.of(
                                "model", "models/" + EMBEDDING_MODEL,
                                "content", Map.of("parts", new Object[]{Map.of("text", text)}),
                                "taskType", toProviderTaskType(taskType)
                );
        }

        static String toProviderTaskType(AiEmbeddingTaskType taskType) {
                if (taskType == null) {
                        return "RETRIEVAL_DOCUMENT";
                }
                return switch (taskType) {
                        case DOCUMENT -> "RETRIEVAL_DOCUMENT";
                        case QUERY -> "RETRIEVAL_QUERY";
                };
        }

        /**
         * Batch embedding: one provider call per batch of texts, bounded in-flight requests.
         * Gemini's batchEmbedContents endpoint accepts up to 100 texts per request; a bounded
         * pool of concurrent requests keeps a large catalog from hammering the provider while
         * never falling back to one call per item in sequence.
         */
        public List<List<Double>> embedTexts(List<String> texts, AiEmbeddingTaskType taskType) {
                if (texts == null || texts.isEmpty()) {
                        return List.of();
                }
                if (texts.size() == 1) {
                        List<Double> single = embedText(texts.get(0), taskType);
                        return single.isEmpty() ? List.of() : List.of(single);
                }

                List<List<String>> batches = partition(texts, EMBED_BATCH_SIZE);
                ExecutorService executor = Executors.newFixedThreadPool(
                        Math.min(EMBED_MAX_IN_FLIGHT, batches.size()));
                try {
                        List<Future<List<List<Double>>>> futures = new ArrayList<>(batches.size());
                        for (List<String> batch : batches) {
                                futures.add(executor.submit(() -> embedBatch(batch, taskType)));
                        }
                        List<List<Double>> result = new ArrayList<>(texts.size());
                        for (Future<List<List<Double>>> future : futures) {
                                try {
                                        result.addAll(future.get(EMBED_BATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS));
                                } catch (Exception ex) {
                                        // A failed batch yields empty embeddings; the index skips those rows.
                                        return List.of();
                                }
                        }
                        return result;
                } finally {
                        executor.shutdownNow();
                }
        }

        private List<List<Double>> embedBatch(List<String> texts, AiEmbeddingTaskType taskType) {
                String apiKey = apiSecretsProvider.get(IntegrationKeyCatalog.GOOGLE_AI_STUDIO_API_KEY)
                                .orElseThrow(() -> new IllegalStateException("Missing Google AI Studio API key"));

                String providerTaskType = toProviderTaskType(taskType);
                Object[] requests = texts.stream()
                                .map(text -> Map.of(
                                                "model", "models/" + EMBEDDING_MODEL,
                                                "content", Map.of("parts", new Object[]{Map.of("text", text)}),
                                                "taskType", providerTaskType))
                                .toArray();

                Map<String, Object> payload = Map.of("requests", Objects.requireNonNull(requests));

                String raw = restClient.post()
                                .uri(uriBuilder -> uriBuilder
                                                .path("/v1beta/models/" + EMBEDDING_MODEL + ":batchEmbedContents")
                                                .queryParam("key", apiKey)
                                                .build())
                                .body(Objects.requireNonNull(payload))
                                .retrieve()
                                .body(String.class);

                if (raw == null || raw.isBlank()) {
                        return List.of();
                }

                try {
                        JsonNode embeddings = objectMapper.readTree(raw).path("embeddings");
                        if (!embeddings.isArray()) {
                                return List.of();
                        }
                        List<List<Double>> result = new ArrayList<>(embeddings.size());
                        for (JsonNode embedding : embeddings) {
                                JsonNode values = embedding.path("values");
                                List<Double> vector = new ArrayList<>(values.size());
                                for (JsonNode value : values) {
                                        vector.add(value.asDouble());
                                }
                                result.add(vector);
                        }
                        return result;
                } catch (Exception ex) {
                        return List.of();
                }
        }

        private static List<List<String>> partition(List<String> texts, int size) {
                List<List<String>> batches = new ArrayList<>();
                for (int index = 0; index < texts.size(); index += size) {
                        batches.add(texts.subList(index, Math.min(index + size, texts.size())));
                }
                return batches;
        }
}
