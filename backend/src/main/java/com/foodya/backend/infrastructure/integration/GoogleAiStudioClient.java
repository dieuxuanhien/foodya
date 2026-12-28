package com.foodya.backend.infrastructure.integration;

import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.infrastructure.config.ApiSecretsProvider;
import com.foodya.backend.application.constants.IntegrationKeyCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Component
public class GoogleAiStudioClient {

    private static final Logger LOG = LoggerFactory.getLogger(GoogleAiStudioClient.class);
    private static final String GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com";
        private static final String DEFAULT_GENERATION_MODEL = "gemini-3.1-flash-lite";
        private static final String EMBEDDING_MODEL = "gemini-embedding-001";
        /**
         * gemini-embedding-001 returns 3072 dimensions by default, but the catalog column is
         * {@code vector(768)} (V15). Truncating Matryoshka embeddings to 768 is the documented,
         * supported way to shrink them; without this the insert is rejected and every rebuild
         * writes nothing.
         */
        private static final int EMBEDDING_DIMENSIONS = 768;
    // Leave time for retrieval and persistence within the mobile client timeout.
    private static final long GENERATION_TIMEOUT_SECONDS = 10;
    private static final long GENERATION_CONNECT_TIMEOUT_MILLIS = 1_000;
    private static final double GENERATION_TEMPERATURE = 0.2;
    private static final int GENERATION_MAX_OUTPUT_TOKENS = 512;
    // batchEmbedContents accepts at most 100 requests per call.
    private static final int EMBED_BATCH_SIZE = 100;
    // Bounded in-flight batch requests; never one provider call per item in sequence.
    private static final int EMBED_MAX_IN_FLIGHT = 2;
    private static final long EMBED_BATCH_TIMEOUT_SECONDS = 60;
    /** The free tier rejects bursts; retry with backoff instead of dropping the batch. */
    private static final int EMBED_MAX_ATTEMPTS = 5;

    private final RestClient restClient;
    private final RestClient generationRestClient;
    private final RestClient queryRestClient;
    private final ApiSecretsProvider apiSecretsProvider;
        private final ObjectMapper objectMapper;
    private final AiProviderCircuitBreaker circuitBreaker;
    /**
     * Provider models are retired on the provider's schedule, not ours. Keeping the name in
     * configuration means a retired model is a deployment change, not a code change — a fixed
     * constant silently degraded every answer to the fallback list when it stopped being served.
     */
    private final String generationModel;

        @org.springframework.beans.factory.annotation.Autowired
        public GoogleAiStudioClient(ApiSecretsProvider apiSecretsProvider,
                                                                 ObjectMapper objectMapper,
                                     @org.springframework.beans.factory.annotation.Value(
                                             "${foodya.ai.generation-model:gemini-3.1-flash-lite}") String generationModel) {
        this(apiSecretsProvider, objectMapper, new AiProviderCircuitBreaker(3, 30_000L), generationModel);
        }

        GoogleAiStudioClient(ApiSecretsProvider apiSecretsProvider,
                             ObjectMapper objectMapper,
                             AiProviderCircuitBreaker circuitBreaker) {
        this(apiSecretsProvider, objectMapper, circuitBreaker, DEFAULT_GENERATION_MODEL);
        }

        GoogleAiStudioClient(ApiSecretsProvider apiSecretsProvider,
                             ObjectMapper objectMapper,
                             AiProviderCircuitBreaker circuitBreaker,
                             String generationModel) {
        this.apiSecretsProvider = apiSecretsProvider;
                this.objectMapper = objectMapper;
        this.circuitBreaker = circuitBreaker;
        this.generationModel = generationModel == null || generationModel.isBlank()
                ? DEFAULT_GENERATION_MODEL
                : generationModel;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(GENERATION_CONNECT_TIMEOUT_MILLIS))
                .build();
        JdkClientHttpRequestFactory embeddingRequestFactory = new JdkClientHttpRequestFactory(httpClient);
        embeddingRequestFactory.setReadTimeout(Duration.ofSeconds(EMBED_BATCH_TIMEOUT_SECONDS));
        this.restClient = RestClient.builder().requestFactory(embeddingRequestFactory).baseUrl(GEMINI_ENDPOINT).build();
        JdkClientHttpRequestFactory queryRequestFactory = new JdkClientHttpRequestFactory(httpClient);
        queryRequestFactory.setReadTimeout(Duration.ofSeconds(3));
        this.queryRestClient = RestClient.builder().requestFactory(queryRequestFactory).baseUrl(GEMINI_ENDPOINT).build();
        JdkClientHttpRequestFactory generationRequestFactory = new JdkClientHttpRequestFactory(httpClient);
        generationRequestFactory.setReadTimeout(Duration.ofSeconds(GENERATION_TIMEOUT_SECONDS));
        this.generationRestClient = RestClient.builder()
                .requestFactory(generationRequestFactory)
                .baseUrl(GEMINI_ENDPOINT)
                .build();
    }

    public String generateRecommendationDraft(String systemInstruction, String userContent) {
        if (!circuitBreaker.allowRequest()) {
            throw new IllegalStateException("AI provider circuit breaker is open");
        }

        String apiKey = apiSecretsProvider.get(IntegrationKeyCatalog.GOOGLE_AI_STUDIO_API_KEY)
                .orElseThrow(() -> new IllegalStateException("Missing Google AI Studio API key"));

        Map<String, Object> payload = buildGenerationPayload(systemInstruction, userContent);

        try {
            String raw = generationRestClient.post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1beta/models/" + generationModel + ":generateContent")
                            .queryParam("key", apiKey)
                            .build())
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            circuitBreaker.recordSuccess();
            return raw;
        } catch (HttpClientErrorException.TooManyRequests ex) {
            LOG.warn("AI generation provider rate-limited model {} (HTTP 429)", generationModel);
            circuitBreaker.recordQuotaExhausted();
            throw ex;
        } catch (org.springframework.web.client.HttpStatusCodeException ex) {
            LOG.warn("AI generation provider returned HTTP {} for model {}",
                    ex.getStatusCode().value(), generationModel);
            circuitBreaker.recordFailure();
            throw ex;
        } catch (RuntimeException ex) {
            Throwable cause = ex.getCause();
            LOG.warn("AI generation request failed for model {} ({}; cause={})",
                    generationModel,
                    ex.getClass().getSimpleName(),
                    cause == null ? "none" : cause.getClass().getSimpleName());
            circuitBreaker.recordFailure();
            throw ex;
        }
    }

    /**
     * The generation payload keeps the system instruction in its own provider field and
     * constrains the response to the recommendation schema. Free-text output is impossible.
     */
    static Map<String, Object> buildGenerationPayload(String systemInstruction, String userContent) {
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", GENERATION_TEMPERATURE);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildRecommendationResponseSchema());
        generationConfig.put("maxOutputTokens", GENERATION_MAX_OUTPUT_TOKENS);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("systemInstruction",
                Map.of("parts", new Object[]{Map.of("text", systemInstruction)}));
        payload.put("contents", new Object[]{
                Map.of("role", "user", "parts", new Object[]{Map.of("text", userContent)})
        });
        payload.put("generationConfig", generationConfig);
        return payload;
    }

    /**
     * Gemini responseSchema for { recommendations: [{menu_item_id, reason}], answer }.
     */
    static Map<String, Object> buildRecommendationResponseSchema() {
        Map<String, Object> recommendationProperties = new LinkedHashMap<>();
        recommendationProperties.put("menu_item_id", Map.of("type", "STRING"));
        recommendationProperties.put("reason", Map.of("type", "STRING"));

        Map<String, Object> recommendationItem = new LinkedHashMap<>();
        recommendationItem.put("type", "OBJECT");
        recommendationItem.put("properties", recommendationProperties);
        recommendationItem.put("required", List.of("menu_item_id", "reason"));

        Map<String, Object> recommendations = new LinkedHashMap<>();
        recommendations.put("type", "ARRAY");
        recommendations.put("items", recommendationItem);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("recommendations", recommendations);
        properties.put("answer", Map.of("type", "STRING"));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        schema.put("properties", properties);
        schema.put("required", List.of("recommendations", "answer"));
        return schema;
    }

        public List<Double> embedText(String text, AiEmbeddingTaskType taskType) {
                String apiKey = apiSecretsProvider.get(IntegrationKeyCatalog.GOOGLE_AI_STUDIO_API_KEY)
                                .orElseThrow(() -> new IllegalStateException("Missing Google AI Studio API key"));

                // Gemini embedContent: the field is `taskType`; allowed retrieval values are
                // RETRIEVAL_QUERY (the search text) and RETRIEVAL_DOCUMENT (the indexed text).
                Map<String, Object> payload = buildEmbeddingPayload(text, taskType);

                String raw = null;
                // A rate-limited interactive query can fall back to catalog search immediately.
                int attempts = taskType == AiEmbeddingTaskType.QUERY ? 1 : EMBED_MAX_ATTEMPTS;
                for (int attempt = 1; attempt <= attempts; attempt++) {
                        try {
                                raw = (taskType == AiEmbeddingTaskType.QUERY ? queryRestClient : restClient).post()
                                                .uri(uriBuilder -> uriBuilder
                                                                .path("/v1beta/models/" + EMBEDDING_MODEL + ":embedContent")
                                                                .queryParam("key", apiKey)
                                                                .build())
                                                .body(Objects.requireNonNull(payload))
                                                .retrieve()
                                                .body(String.class);
                                break;
                        } catch (HttpClientErrorException.TooManyRequests ex) {
                                if (attempt == attempts) {
                                        LOG.warn("Embedding rate limited after {} attempts", attempt);
                                        return List.of();
                                }
                                sleepBackoff(attempt);
                        }
                }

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
                                "taskType", toProviderTaskType(taskType),
                                "outputDimensionality", EMBEDDING_DIMENSIONS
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
                        for (int index = 0; index < futures.size(); index++) {
                                List<String> batch = batches.get(index);
                                try {
                                        List<List<Double>> batchResult =
                                                        futures.get(index).get(EMBED_BATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                                        if (batchResult.size() == batch.size()) {
                                                result.addAll(batchResult);
                                        } else {
                                                LOG.warn("Embedding batch returned {} of {} vectors",
                                                                batchResult.size(), batch.size());
                                                addEmptyVectors(result, batch.size());
                                        }
                                } catch (Exception ex) {
                                        // Keep the batches that did succeed; the index skips empty
                                        // vectors and re-embeds them on the next rebuild.
                                        LOG.warn("Embedding batch failed: {}", ex.getMessage());
                                        addEmptyVectors(result, batch.size());
                                }
                        }
                        return result;
                } finally {
                        executor.shutdownNow();
                }
        }

        private static void addEmptyVectors(List<List<Double>> target, int count) {
                for (int index = 0; index < count; index++) {
                        target.add(List.of());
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
                                                "taskType", providerTaskType,
                                                "outputDimensionality", EMBEDDING_DIMENSIONS))
                                .toArray();

                Map<String, Object> payload = Map.of("requests", Objects.requireNonNull(requests));

                String raw = null;
                for (int attempt = 1; attempt <= EMBED_MAX_ATTEMPTS; attempt++) {
                        try {
                                raw = restClient.post()
                                                .uri(uriBuilder -> uriBuilder
                                                                .path("/v1beta/models/" + EMBEDDING_MODEL + ":batchEmbedContents")
                                                                .queryParam("key", apiKey)
                                                                .build())
                                                .body(Objects.requireNonNull(payload))
                                                .retrieve()
                                                .body(String.class);
                                break;
                        } catch (HttpClientErrorException.TooManyRequests ex) {
                                if (attempt == EMBED_MAX_ATTEMPTS) {
                                        LOG.warn("Embedding batch rate limited after {} attempts", attempt);
                                        return List.of();
                                }
                                sleepBackoff(attempt);
                        }
                }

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
                        LOG.warn("Embedding batch parse failed: {}", ex.getMessage());
                        return List.of();
                }
        }

        private static void sleepBackoff(int attempt) {
                try {
                        // Exponential backoff with jitter; the free tier rejects short bursts.
                        long backoffMillis = Math.min(15_000L, 1_000L * (1L << (attempt - 1)));
                        backoffMillis += (long) (Math.random() * 500);
                        TimeUnit.MILLISECONDS.sleep(backoffMillis);
                } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Embedding retry interrupted", ie);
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
