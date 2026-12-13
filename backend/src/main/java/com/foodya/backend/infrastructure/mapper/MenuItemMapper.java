package com.foodya.backend.infrastructure.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import com.foodya.backend.infrastructure.persistence.models.MenuItemPersistenceModel;
import org.springframework.stereotype.Component;

@Component
public class MenuItemMapper {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public MenuItem toDomain(MenuItemPersistenceModel model) {
        if (model == null) {
            return null;
        }

        MenuItem domain = new MenuItem();
        domain.setId(model.getId());
        domain.setRestaurantId(model.getRestaurantId());
        domain.setCategoryId(model.getCategoryId());
        domain.setTaxonomyCodes(model.getTaxonomyCodes());
        domain.setName(model.getName());
        domain.setDescription(model.getDescription());
        domain.setImageUrl(model.getImageUrl());
        domain.setPrice(model.getPrice());
        domain.setActive(model.isActive());
        domain.setAvailable(model.isAvailable());
        domain.setDeletedAt(model.getDeletedAt());
        domain.setCreatedAt(model.getCreatedAt());
        domain.setUpdatedAt(model.getUpdatedAt());
        domain.setMetadata(toMetadata(model.getMetadata()));
        return domain;
    }

    public MenuItemPersistenceModel toPersistence(MenuItem domain) {
        if (domain == null) {
            return null;
        }

        MenuItemPersistenceModel model = new MenuItemPersistenceModel();
        model.setId(domain.getId());
        model.setRestaurantId(domain.getRestaurantId());
        model.setCategoryId(domain.getCategoryId());
        model.setTaxonomyCodes(domain.getTaxonomyCodes());
        model.setName(domain.getName());
        model.setDescription(domain.getDescription());
        model.setImageUrl(domain.getImageUrl());
        model.setPrice(domain.getPrice());
        model.setActive(domain.isActive());
        model.setAvailable(domain.isAvailable());
        model.setDeletedAt(domain.getDeletedAt());
        model.setCreatedAt(domain.getCreatedAt());
        model.setUpdatedAt(domain.getUpdatedAt());
        model.setMetadata(toJson(domain.getMetadata()));
        // The lexical path compares against search_text; leaving it NULL on write makes new
        // items permanently invisible to trigram retrieval. Accent-normalized here to match the
        // convention the seeded migrations (V45) and the trigram GIN index (V39/V44) use.
        model.setSearchText(lexicalSearchText(domain));
        return model;
    }

    private static String lexicalSearchText(MenuItem domain) {
        StringBuilder text = new StringBuilder();
        appendSearch(text, domain.getName());
        appendSearch(text, domain.getDescription());
        MenuItemMetadata metadata = domain.getMetadata();
        if (metadata != null) {
            appendSearch(text, metadata.getNameVi());
            appendSearch(text, metadata.getNameEn());
            appendSearch(text, metadata.getDescriptionVi());
            appendSearch(text, metadata.getDescriptionEn());
            appendSearch(text, metadata.getCuisineType());
            appendAllSearch(text, metadata.getIngredients());
            appendAllSearch(text, metadata.getDietaryTags());
            appendAllSearch(text, metadata.getMealTypes());
        }
        return stripAccents(text.toString());
    }

    private static void appendSearch(StringBuilder text, String value) {
        if (value != null && !value.isBlank()) {
            text.append(' ').append(value);
        }
    }

    private static void appendAllSearch(StringBuilder text, java.util.List<String> values) {
        if (values == null) {
            return;
        }
        values.forEach(value -> appendSearch(text, value));
    }

    private static String stripAccents(String value) {
        String lowered = value.toLowerCase(java.util.Locale.ROOT).replace('đ', 'd');
        String normalized = java.text.Normalizer.normalize(lowered, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return normalized.replaceAll("[^\\p{L}\\p{Nd}]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private MenuItemMetadata toMetadata(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readValue(json, MenuItemMetadata.class);
        } catch (Exception ex) {
            // Malformed metadata must not break catalog reads; retrieval treats it as absent.
            return null;
        }
    }

    private String toJson(MenuItemMetadata metadata) {
        if (metadata == null) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(metadata);
        } catch (Exception ex) {
            return null;
        }
    }
}
