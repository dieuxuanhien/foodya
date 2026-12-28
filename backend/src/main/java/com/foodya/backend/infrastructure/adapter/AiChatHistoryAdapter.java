package com.foodya.backend.infrastructure.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.AiChatHistoryData;
import com.foodya.backend.application.ports.out.AiChatHistoryPort;
import com.foodya.backend.domain.entities.AiChatHistory;
import com.foodya.backend.domain.value_objects.AllergenConstraint;
import com.foodya.backend.infrastructure.mapper.AiChatHistoryMapper;
import com.foodya.backend.infrastructure.repository.AiChatHistoryRepository;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
public class AiChatHistoryAdapter implements AiChatHistoryPort {

    private final AiChatHistoryRepository repository;
    private final AiChatHistoryMapper mapper;

    private final ObjectMapper json;

    public AiChatHistoryAdapter(AiChatHistoryRepository repository, AiChatHistoryMapper mapper, ObjectMapper json) {
        this.json = json;
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public AiChatHistoryData save(AiChatHistoryData chatHistory) {
        AiChatHistory saved = mapper.toDomain(repository.save(Objects.requireNonNull(mapper.toPersistence(toEntity(Objects.requireNonNull(chatHistory))))));
        return toData(saved);
    }

    @Override
    public List<AiChatHistoryData> findByUserIdOrderByCreatedAtDesc(UUID userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(mapper::toDomain)
                .map(this::toData)
                .toList();
    }

    @Override
    public List<AiChatHistoryData> findTop3ByUserIdOrderByCreatedAtDesc(UUID userId) {
        List<AiChatHistoryData> recent = repository.findTop3ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(mapper::toDomain)
                .map(this::toData)
                .toList();
        if (!recent.isEmpty()) {
            AiChatHistoryData last = recent.get(0);
            last.setChosenIds(chosenIds(last.getRetrievalTraceJson()));
        }
        return recent;
    }

    private List<UUID> chosenIds(String trace) {
        if (trace == null || trace.isBlank()) return List.of();
        try {
            JsonNode root = json.readTree(trace);
            if (root == null || !root.path("chosen_ids").isArray()) return List.of();
            List<UUID> ids = new ArrayList<>();
            for (JsonNode id : root.path("chosen_ids")) {
                ids.add(UUID.fromString(id.asText()));
            }
            return ids;
        } catch (JsonProcessingException | IllegalArgumentException malformedTrace) {
            // Old chats without a usable trace are still valid history.
            return List.of();
        }
    }

    @Override
    public long deleteByCreatedAtBefore(OffsetDateTime cutoff) {
        return repository.deleteByCreatedAtBefore(cutoff);
    }

    private AiChatHistory toEntity(AiChatHistoryData model) {
        AiChatHistory entity = new AiChatHistory();
        entity.setId(model.getId());
        entity.setUserId(model.getUserId());
        entity.setPrompt(model.getPrompt());
        entity.setResponseSummary(model.getResponseSummary());
        entity.setContextLatitude(model.getContextLatitude());
        entity.setContextLongitude(model.getContextLongitude());
        entity.setWeatherH3IndexRes8(model.getWeatherH3IndexRes8());
        entity.setExcludedAllergens(AllergenConstraint.serialize(model.getExcludedAllergens()));
        entity.setRetrievalTraceJson(model.getRetrievalTraceJson());
        return entity;
    }

    private AiChatHistoryData toData(AiChatHistory entity) {
        AiChatHistoryData data = new AiChatHistoryData();
        data.setId(entity.getId());
        data.setUserId(entity.getUserId());
        data.setPrompt(entity.getPrompt());
        data.setResponseSummary(entity.getResponseSummary());
        data.setContextLatitude(entity.getContextLatitude());
        data.setContextLongitude(entity.getContextLongitude());
        data.setWeatherH3IndexRes8(entity.getWeatherH3IndexRes8());
        data.setExcludedAllergens(AllergenConstraint.deserialize(entity.getExcludedAllergens()));
        data.setRetrievalTraceJson(entity.getRetrievalTraceJson());
        data.setCreatedAt(entity.getCreatedAt());
        return data;
    }
}
