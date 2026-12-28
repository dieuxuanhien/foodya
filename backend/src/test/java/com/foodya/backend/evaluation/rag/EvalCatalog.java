package com.foodya.backend.evaluation.rag;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The seeded catalog used by the RAG evaluation harness. Mirrors
 * {@code src/test/resources/rag/eval-catalog.json}; every golden-set item name must exist here.
 */
public record EvalCatalog(List<EvalRestaurant> restaurants) {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public EvalCatalog {
        restaurants = restaurants == null ? List.of() : List.copyOf(restaurants);
    }

    public static EvalCatalog load(Path path) throws IOException {
        return OBJECT_MAPPER.readValue(path.toFile(), EvalCatalog.class);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EvalRestaurant(
            String key,
            String name,
            String cuisineType,
            double avgRating,
            boolean open,
            double latitude,
            double longitude,
            List<EvalMenuItem> items) {

        public EvalRestaurant {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EvalMenuItem(
            String name,
            String description,
            long price,
            boolean available) {
    }

    public int itemCount() {
        int count = 0;
        for (EvalRestaurant restaurant : restaurants) {
            count += restaurant.items().size();
        }
        return count;
    }

    /** Items the index should contain: unavailable items are never indexed or retrieved. */
    public int availableItemCount() {
        int count = 0;
        for (EvalRestaurant restaurant : restaurants) {
            for (EvalMenuItem item : restaurant.items()) {
                if (item.available()) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Every menu item name in the seeded catalog. */
    public List<String> itemNames() {
        List<String> names = new ArrayList<>(itemCount());
        for (EvalRestaurant restaurant : restaurants) {
            for (EvalMenuItem item : restaurant.items()) {
                names.add(item.name());
            }
        }
        return names;
    }
}
