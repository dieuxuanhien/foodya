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
        return model;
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
