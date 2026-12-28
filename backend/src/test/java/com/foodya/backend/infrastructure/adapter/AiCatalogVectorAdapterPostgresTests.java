package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.application.dto.AiCatalogSearchQuery;
import com.foodya.backend.application.dto.AiCatalogVectorHit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the vector port against a real PostgreSQL + pgvector instance. The H2 test profile
 * cannot run this path, which is how a misconfigured ivfflat index previously shipped green.
 *
 * <p>The central assertion is the acceptance criterion for #18: a budget-constrained query
 * returns only in-budget items, and the filtering happens in the database before vector
 * ordering, not in Java afterwards.
 */
@Testcontainers(disabledWithoutDocker = true)
class AiCatalogVectorAdapterPostgresTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16");

    private static JdbcTemplate jdbcTemplate;
    private static AiCatalogVectorAdapter adapter;

    @BeforeAll
    static void setUpDatabase() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbcTemplate = new JdbcTemplate(dataSource);
        adapter = new AiCatalogVectorAdapter(jdbcTemplate);

        jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbcTemplate.execute("DROP TABLE IF EXISTS ai_catalog_chunks");
        jdbcTemplate.execute("DROP TABLE IF EXISTS menu_items");
        jdbcTemplate.execute("DROP TABLE IF EXISTS restaurants");
        jdbcTemplate.execute("""
                CREATE TABLE restaurants (
                    is_open BOOLEAN NOT NULL DEFAULT TRUE,
                    id UUID PRIMARY KEY,
                    name TEXT NOT NULL,
                    cuisine_type TEXT NOT NULL,
                    status TEXT NOT NULL,
                    avg_rating NUMERIC(3,2) NOT NULL DEFAULT 0,
                    h3_index_res9 TEXT NOT NULL
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE menu_items (
                    id UUID PRIMARY KEY,
                    restaurant_id UUID NOT NULL REFERENCES restaurants(id),
                    name TEXT NOT NULL,
                    description TEXT,
                    price NUMERIC(12,2) NOT NULL,
                    is_active BOOLEAN NOT NULL DEFAULT TRUE,
                    is_available BOOLEAN NOT NULL DEFAULT TRUE,
                    deleted_at TIMESTAMP WITH TIME ZONE,
                    metadata TEXT
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE ai_catalog_chunks (
                    id UUID PRIMARY KEY,
                    menu_item_id UUID NOT NULL REFERENCES menu_items(id),
                    restaurant_id UUID NOT NULL REFERENCES restaurants(id),
                    chunk_text TEXT NOT NULL,
                    chunk_metadata TEXT NOT NULL,
                    content_hash TEXT,
                    embedding_text TEXT NOT NULL,
                    embedding vector(768)
                )
                """);
    }

    @BeforeEach
    void cleanCatalog() {
        jdbcTemplate.execute("TRUNCATE ai_catalog_chunks, menu_items, restaurants");
    }

    @Test
    void budgetConstraintReturnsOnlyInBudgetItemsFromTheDatabase() {
        UUID kitchen = seedRestaurant("Budget Kitchen", "vietnamese", "cell-a", "4.5");
        UUID cheap = seedItem(kitchen, "Com Ga 45k", "45000", "{\"allergens\":[\"gluten\"]}", true, true);
        UUID pricey = seedItem(kitchen, "Steak Premium 150k", "150000", "{\"allergens\":[\"gluten\"]}", true, true);
        seedChunk(kitchen, cheap);
        seedChunk(kitchen, pricey);

        List<AiCatalogVectorHit> hits = adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), new BigDecimal("50000"), null, Set.of(), Set.of()));

        assertThat(hits).extracting(AiCatalogVectorHit::menuItemId).containsExactly(cheap);
    }

    @Test
    void returnsMinOfLimitAndMatchingRows() {
        UUID kitchen = seedRestaurant("Limit Kitchen", "vietnamese", "cell-a", "4.5");
        UUID first = seedItem(kitchen, "Pho Bo", "50000", "{\"allergens\":[\"gluten\"]}", true, true);
        UUID second = seedItem(kitchen, "Pho Ga", "52000", "{\"allergens\":[\"gluten\"]}", true, true);
        UUID third = seedItem(kitchen, "Pho Chay", "48000", "{\"allergens\":[\"gluten\"]}", true, true);
        seedChunk(kitchen, first);
        seedChunk(kitchen, second);
        seedChunk(kitchen, third);

        assertThat(adapter.search(AiCatalogSearchQuery.active(
                embedding(), 2, Set.of(), null, null, Set.of(), Set.of())))
                .hasSize(2);
        assertThat(adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), null, null, Set.of(), Set.of())))
                .hasSize(3);
        assertThat(adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), new BigDecimal("10000"), null, Set.of(), Set.of())))
                .isEmpty();
    }

    @Test
    void allergenFilterExcludesContainingAndUnknownItems() {
        UUID kitchen = seedRestaurant("Allergen Kitchen", "vietnamese", "cell-a", "4.5");
        UUID peanut = seedItem(kitchen, "Pad Thai", "60000", "{\"allergens\":[\"peanut\"]}", true, true);
        UUID unknown = seedItem(kitchen, "House Special", "60000", "{\"allergens\":[\"unknown\"]}", true, true);
        UUID noData = seedItem(kitchen, "Mystery Dish", "60000", null, true, true);
        UUID safe = seedItem(kitchen, "Steamed Rice", "20000", "{\"allergens\":[\"gluten\"]}", true, true);
        seedChunk(kitchen, peanut);
        seedChunk(kitchen, unknown);
        seedChunk(kitchen, noData);
        seedChunk(kitchen, safe);

        List<AiCatalogVectorHit> hits = adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), null, null, Set.of(), Set.of("peanut")));

        assertThat(hits).extracting(AiCatalogVectorHit::menuItemId).containsExactly(safe);
    }

    @Test
    void h3CellsAndCuisineMembershipFilterInSql() {
        UUID vietnamese = seedRestaurant("Pho Saigon", "vietnamese", "cell-a", "4.5");
        UUID korean = seedRestaurant("Seoul Kitchen", "korean", "cell-b", "4.5");
        UUID pho = seedItem(vietnamese, "Pho Bo", "60000", "{\"allergens\":[\"gluten\"]}", true, true);
        UUID bibimbap = seedItem(korean, "Bibimbap", "70000", "{\"allergens\":[\"gluten\"]}", true, true);
        seedChunk(vietnamese, pho);
        seedChunk(korean, bibimbap);

        assertThat(adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of("cell-a"), null, null, Set.of(), Set.of())))
                .extracting(AiCatalogVectorHit::menuItemId)
                .containsExactly(pho);

        assertThat(adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), null, null, Set.of("korean"), Set.of())))
                .extracting(AiCatalogVectorHit::menuItemId)
                .containsExactly(bibimbap);
    }

    @Test
    void inactiveUnavailableOrUnapprovedRowsAreNeverRetrieved() {
        UUID active = seedRestaurant("Active Kitchen", "vietnamese", "cell-a", "4.5");
        UUID inactive = seedRestaurant("Inactive Kitchen", "vietnamese", "cell-a", "4.5");
        jdbcTemplate.update("UPDATE restaurants SET status = 'INACTIVE' WHERE id = ?", inactive);

        UUID live = seedItem(active, "Live Dish", "50000", "{\"allergens\":[\"gluten\"]}", true, true);
        UUID hidden = seedItem(active, "Inactive Dish", "50000", "{\"allergens\":[\"gluten\"]}", false, true);
        UUID outOfStock = seedItem(active, "Unavailable Dish", "50000", "{\"allergens\":[\"gluten\"]}", true, false);
        UUID fromInactive = seedItem(inactive, "Inactive Restaurant Dish", "50000", "{\"allergens\":[\"gluten\"]}", true, true);
        seedChunk(active, live);
        seedChunk(active, hidden);
        seedChunk(active, outOfStock);
        seedChunk(inactive, fromInactive);

        assertThat(adapter.search(AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), null, null, Set.of(), Set.of())))
                .extracting(AiCatalogVectorHit::menuItemId)
                .containsExactly(live);
    }

    @Test
    void activeClosedShopsAreExcludedAndCuisineUsesCatalogMetadataSpelling() {
        UUID shop = seedRestaurant("Local", "fusion", "cell-a", "4.5");
        UUID dish = seedItem(shop, "Bun", "40000", "{\"cuisineType\":\"vietnamese\"}", true, true);
        seedChunk(shop, dish);
        AiCatalogSearchQuery query = AiCatalogSearchQuery.active(
                embedding(), 10, Set.of(), null, null, Set.of("vietnamese"), Set.of());
        assertThat(adapter.search(query)).extracting(AiCatalogVectorHit::menuItemId).containsExactly(dish);
        jdbcTemplate.update("UPDATE restaurants SET is_open = FALSE WHERE id = ?", shop);
        assertThat(adapter.search(query)).isEmpty();
    }

    private static UUID seedRestaurant(String name, String cuisine, String cell, String rating) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO restaurants (id, name, cuisine_type, status, avg_rating, h3_index_res9) "
                        + "VALUES (?, ?, ?, 'ACTIVE', ?, ?)",
                id, name, cuisine, new BigDecimal(rating), cell);
        return id;
    }

    private static UUID seedItem(UUID restaurantId,
                                 String name,
                                 String price,
                                 String metadata,
                                 boolean active,
                                 boolean available) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, description, price, is_active, is_available, metadata) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, restaurantId, name, name + " description", new BigDecimal(price), active, available, metadata);
        return id;
    }

    private static void seedChunk(UUID restaurantId, UUID menuItemId) {
        String vector = vectorLiteral();
        jdbcTemplate.update(
                "INSERT INTO ai_catalog_chunks (id, menu_item_id, restaurant_id, chunk_text, chunk_metadata, "
                        + "embedding_text, embedding) VALUES (?, ?, ?, ?, '{}', ?, CAST(? AS vector))",
                UUID.randomUUID(), menuItemId, restaurantId, "chunk", vector, vector);
    }

    private static List<Double> embedding() {
        List<Double> values = new ArrayList<>(768);
        for (int i = 0; i < 768; i++) {
            values.add(i == 0 ? 1.0 : 0.0);
        }
        return values;
    }

    private static String vectorLiteral() {
        StringBuilder literal = new StringBuilder("[1");
        for (int i = 1; i < 768; i++) {
            literal.append(",0");
        }
        return literal.append(']').toString();
    }
}
