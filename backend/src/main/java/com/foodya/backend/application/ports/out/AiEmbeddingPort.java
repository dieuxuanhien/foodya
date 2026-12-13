package com.foodya.backend.application.ports.out;

import java.util.List;

public interface AiEmbeddingPort {

    /**
     * Embed {@code text} with the given task type. Document indexing and query embedding must
     * use distinct task types; passing the same one for both measurably hurts recall.
     */
    List<Double> embedText(String text, AiEmbeddingTaskType taskType);
}
