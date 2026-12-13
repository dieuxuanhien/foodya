package com.foodya.backend.application.ports.out;

import java.util.List;

public interface AiEmbeddingPort {

    List<Double> embedText(String text);

    /**
     * Embed several texts in one logical request. Implementations must batch or bound
     * parallelism — never issue one provider call per item in sequence.
     */
    List<List<Double>> embedTexts(List<String> texts);
}
