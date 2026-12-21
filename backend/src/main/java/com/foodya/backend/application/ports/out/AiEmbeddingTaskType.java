package com.foodya.backend.application.ports.out;

/**
 * Asymmetric embedding task type. Adding a document to the index and searching it are not the
 * same task; Gemini maps these to {@code RETRIEVAL_DOCUMENT} and {@code RETRIEVAL_QUERY}.
 */
public enum AiEmbeddingTaskType {
    DOCUMENT,
    QUERY
}
