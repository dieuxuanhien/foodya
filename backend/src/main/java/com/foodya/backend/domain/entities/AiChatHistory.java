package com.foodya.backend.domain.entities;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public class AiChatHistory {

    private UUID id;

    private UUID userId;

    private String prompt;

    private String responseSummary;

    private BigDecimal contextLatitude;

    private BigDecimal contextLongitude;

    private String weatherH3IndexRes8;

    /**
     * Comma-separated canonical allergen labels active for this turn. A stated allergy is
     * carried forward to later turns of the same chat session.
     */
    private String excludedAllergens;
    private String retrievalTraceJson;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

    public String getExcludedAllergens() {
        return excludedAllergens;
    }

    public void setExcludedAllergens(String excludedAllergens) {
        this.excludedAllergens = excludedAllergens;
    }

    public void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        OffsetDateTime now = OffsetDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    public void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }

    public String getResponseSummary() {
        return responseSummary;
    }

    public void setResponseSummary(String responseSummary) {
        this.responseSummary = responseSummary;
    }

    public BigDecimal getContextLatitude() {
        return contextLatitude;
    }

    public void setContextLatitude(BigDecimal contextLatitude) {
        this.contextLatitude = contextLatitude;
    }

    public BigDecimal getContextLongitude() {
        return contextLongitude;
    }

    public void setContextLongitude(BigDecimal contextLongitude) {
        this.contextLongitude = contextLongitude;
    }

    public String getWeatherH3IndexRes8() {
        return weatherH3IndexRes8;
    }

    public void setWeatherH3IndexRes8(String weatherH3IndexRes8) {
        this.weatherH3IndexRes8 = weatherH3IndexRes8;
    }

    public String getRetrievalTraceJson() {
        return retrievalTraceJson;
    }

    public void setRetrievalTraceJson(String retrievalTraceJson) {
        this.retrievalTraceJson = retrievalTraceJson;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
