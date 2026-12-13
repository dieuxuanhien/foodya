package com.foodya.backend.evaluation.rag;

import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic, offline stand-in for the embedding provider used by the RAG evaluation harness.
 *
 * <p>The production path embeds chunks and queries through {@code AiEmbeddingPort}. The harness
 * must be runnable without a provider key and must produce the same vectors on every run, so the
 * default backend is a 768-dimension hashing embedding: an accent-insensitive bag of unigrams and
 * bigrams projected into the same dimensionality as {@code gemini-embedding-001}.
 *
 * <p><strong>This is not a semantic model.</strong> It measures the retrieval plumbing (indexing,
 * filters, ranking, fusion) rather than the provider's semantic quality. Set
 * {@code FOODYA_EVAL_EMBEDDING=google} and provide {@code GOOGLE_AI_STUDIO_API_KEY} to measure the
 * real provider; the report records which backend produced the numbers.
 *
 * <p>Determinism: {@link String#hashCode()} is specified by the Java language, and every mixing
 * step below is plain integer arithmetic, so the same text yields the same vector on any JVM.
 */
public final class DeterministicLocalEmbedding implements AiEmbeddingPort {

    public static final String MODE = "deterministic-local-hash-768";
    public static final int DIMENSIONS = 768;

    private static final double UNIGRAM_WEIGHT = 1.0;
    private static final double BIGRAM_WEIGHT = 0.6;

    @Override
    public List<Double> embedText(String text, AiEmbeddingTaskType taskType) {
        return embed(text);
    }

    @Override
    public List<List<Double>> embedTexts(List<String> texts, AiEmbeddingTaskType taskType) {
        List<List<Double>> embeddings = new ArrayList<>(texts.size());
        for (String text : texts) {
            embeddings.add(embed(text));
        }
        return embeddings;
    }

    /**
     * Embeds text with the same accent normalisation the retrieval path applies, so the diacritic
     * and diacritic-stripped golden twins are embedded identically.
     */
    static List<Double> embed(String text) {
        double[] vector = new double[DIMENSIONS];
        List<String> tokens = tokenize(text);
        for (int i = 0; i < tokens.size(); i++) {
            addFeature(vector, tokens.get(i), UNIGRAM_WEIGHT);
            if (i + 1 < tokens.size()) {
                addFeature(vector, tokens.get(i) + ' ' + tokens.get(i + 1), BIGRAM_WEIGHT);
            }
        }

        double norm = 0;
        for (double value : vector) {
            norm += value * value;
        }
        norm = Math.sqrt(norm);

        List<Double> embedding = new ArrayList<>(DIMENSIONS);
        for (double value : vector) {
            embedding.add(norm == 0 ? 0.0 : value / norm);
        }
        return embedding;
    }

    private static void addFeature(double[] vector, String feature, double weight) {
        int hash = mix(feature.hashCode());
        int index = Math.floorMod(hash, DIMENSIONS);
        double sign = ((hash >>> 20) & 1) == 0 ? 1.0 : -1.0;
        vector[index] += weight * sign;
    }

    /** Murmur3-style integer finaliser; plain arithmetic so it cannot vary between runs. */
    private static int mix(int value) {
        int hash = value;
        hash ^= hash >>> 16;
        hash *= 0x85EBCA6B;
        hash ^= hash >>> 13;
        hash *= 0xC2B2AE35;
        hash ^= hash >>> 16;
        return hash;
    }

    private static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd');
        List<String> tokens = new ArrayList<>();
        for (String token : normalized.split("[^\\p{L}\\p{Nd}]+")) {
            if (!token.isBlank()) {
                tokens.add(token);
            }
        }
        return tokens;
    }
}
