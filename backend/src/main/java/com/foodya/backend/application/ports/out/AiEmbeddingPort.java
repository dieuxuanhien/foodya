package com.foodya.backend.application.ports.out;

import java.util.List;

public interface AiEmbeddingPort {

    /**
     * Embed {@code text} with the given task type. Document indexing and query embedding must
     * use distinct task types; passing the same one for both measurably hurts recall.
     */
    List<Double> embedText(String text, AiEmbeddingTaskType taskType);

    /**
     * Embed several texts in one logical request. Implementations must batch or bound
     * parallelism — never issue one provider call per item in sequence. All texts share the
     * given task type.
     */
    List<List<Double>> embedTexts(List<String> texts, AiEmbeddingTaskType taskType);
}
