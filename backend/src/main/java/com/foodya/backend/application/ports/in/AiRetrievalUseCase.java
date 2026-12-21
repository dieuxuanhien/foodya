package com.foodya.backend.application.ports.in;

import com.foodya.backend.application.dto.AiRetrievalCandidate;
import com.foodya.backend.application.dto.AiRetrievalRequest;

import java.util.List;

/**
 * Inbound retrieval seam.
 *
 * <p>Returns the ranked candidate list for a request without invoking the language model. This is
 * the boundary the RAG evaluation harness measures recall and ranking quality against, and it is
 * what makes retrieval, filter and fusion behaviour testable without a generation round-trip.
 *
 * <p>Candidate ordering is the shipped deterministic ranking; the caller decides how many to use.
 */
public interface AiRetrievalUseCase {

    List<AiRetrievalCandidate> retrieve(AiRetrievalRequest request);
}
