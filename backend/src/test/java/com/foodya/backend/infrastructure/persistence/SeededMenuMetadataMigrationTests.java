package com.foodya.backend.infrastructure.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Clob;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Acceptance checks for ticket #19 against the real seeded catalog (V46 migration, applied to
 * the H2 test profile). These are data assertions rather than retrieval-ranking assertions:
 * they pin that every seeded item carries authored metadata, that allergens are a positive
 * list with an explicit unknown marker, and that the lexical search text is accent-normalised
 * and free of volatile fields.
 *
 * <p>Run manually, for example:
 * {@code mvn -Dtest=SeededMenuMetadataMigrationTests test}.
 */
@SpringBootTest
@ActiveProfiles("test")
class SeededMenuMetadataMigrationTests {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /** V10 dishes plus the two V12 smoke items, which V45 authors by id. */
    private static final Set<String> AUTHORED_IDS = Set.of(
            "c0c0c0c0-0001-0001-0001-c0c0c0c0c001", "c0c0c0c0-0002-0002-0002-c0c0c0c0c002",
            "c0c0c0c0-0003-0003-0003-c0c0c0c0c003", "c0c0c0c0-0004-0004-0004-c0c0c0c0c004",
            "c0c0c0c0-0005-0005-0005-c0c0c0c0c005", "c0c0c0c0-0006-0006-0006-c0c0c0c0c006",
            "c0c0c0c0-0007-0007-0007-c0c0c0c0c007", "c0c0c0c0-0008-0008-0008-c0c0c0c0c008",
            "c0c0c0c0-0009-0009-0009-c0c0c0c0c009", "c0c0c0c0-0010-0010-0010-c0c0c0c0c010",
            "c0c0c0c0-0011-0011-0011-c0c0c0c0c011", "c0c0c0c0-0012-0012-0012-c0c0c0c0c012",
            "c0c0c0c0-0013-0013-0013-c0c0c0c0c013", "c0c0c0c0-0014-0014-0014-c0c0c0c0c014",
            "c0c0c0c0-0015-0015-0015-c0c0c0c0c015", "c0c0c0c0-0016-0016-0016-c0c0c0c0c016",
            "c0c0c0c0-0017-0017-0017-c0c0c0c0c017", "c0c0c0c0-0018-0018-0018-c0c0c0c0c018",
            "c0c0c0c0-0019-0019-0019-c0c0c0c0c019", "c0c0c0c0-0020-0020-0020-c0c0c0c0c020",
            "c0c0c0c0-0021-0021-0021-c0c0c0c0c021", "c0c0c0c0-0022-0022-0022-c0c0c0c0c022",
            "c0c0c0c0-0023-0023-0023-c0c0c0c0c023",
            "18181818-1818-1818-1818-181818181818", "19191919-1919-1919-1919-191919191919"
    );

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void everySeededMenuItemCarriesMetadataAndANonEmptyAllergenList() {
        List<Map<String, Object>> rows = seededRows();

        assertThat(rows).isNotEmpty();
        for (Map<String, Object> row : rows) {
            String name = text(row.get("name"));
            MenuItemMetadata metadata = metadata(row);
            assertThat(metadata)
                    .as("metadata for %s", name)
                    .isNotNull();
            assertThat(metadata.getAllergens())
                    .as("allergens for %s must be a positive list, never empty", name)
                    .isNotEmpty();
        }
    }

    @Test
    void authoredItemsDeserialiseIntoTheDomainMetadataShape() {
        MenuItemMetadata pho = metadataById("c0c0c0c0-0001-0001-0001-c0c0c0c0c001");

        assertThat(pho.getNameVi()).isEqualTo("Phở Tái");
        assertThat(pho.getNameEn()).isEqualTo("Rare Beef Pho");
        assertThat(pho.getDescriptionVi()).isNotBlank();
        assertThat(pho.getDescriptionEn()).isNotBlank();
        assertThat(pho.getIngredients()).contains("rice noodles", "beef", "fish sauce");
        assertThat(pho.getCuisineType()).isEqualTo("vietnamese");
        assertThat(pho.getMealTypes()).contains("breakfast", "lunch");
        assertThat(pho.getSpicyLevel()).isZero();
        assertThat(pho.getServingSize()).isEqualTo("1 bowl");
        assertThat(pho.getSeasonSuitability()).contains("rainy", "cold");
    }

    @Test
    void allergensDescribeWhatTheDishContains() {
        assertThat(metadataById("c0c0c0c0-0001-0001-0001-c0c0c0c0c001").getAllergens())
                .contains("fish", "fish sauce");
        assertThat(metadataById("c0c0c0c0-0004-0004-0004-c0c0c0c0c004").getAllergens())
                .contains("egg", "shellfish");
        assertThat(metadataById("c0c0c0c0-0010-0010-0010-c0c0c0c0c010").getAllergens())
                .contains("gluten", "dairy");
        assertThat(metadataById("c0c0c0c0-0023-0023-0023-c0c0c0c0c023").getAllergens())
                .containsExactly("soy");
    }

    @Test
    void spicinessAndDietaryTagsAreAuthored() {
        MenuItemMetadata bunBoHue = metadataById("c0c0c0c0-0005-0005-0005-c0c0c0c0c005");
        assertThat(bunBoHue.getSpicyLevel()).isGreaterThanOrEqualTo(1);

        MenuItemMetadata edamame = metadataById("c0c0c0c0-0023-0023-0023-c0c0c0c0c023");
        assertThat(edamame.getDietaryTags()).contains("vegan", "vegetarian");

        MenuItemMetadata noCheesePizza = metadataById("c0c0c0c0-0013-0013-0013-c0c0c0c0c013");
        assertThat(noCheesePizza.getDietaryTags()).contains("vegetarian", "dairy-free");
        assertThat(noCheesePizza.getAllergens()).doesNotContain("dairy");
    }

    @Test
    void nearbySeedCatalogUsesAuthoredCuisineSpecificRecipes() {
        List<Map<String, Object>> nearbyItems = jdbcTemplate.queryForList(
                "SELECT mi.id, mi.name, mi.metadata FROM menu_items mi "
                        + "JOIN restaurants r ON r.id = mi.restaurant_id "
                        + "WHERE CAST(r.id AS VARCHAR) LIKE '200000%'");

        assertThat(nearbyItems).hasSize(150);
        for (Map<String, Object> row : nearbyItems) {
            MenuItemMetadata metadata = metadata(row);
            assertThat(text(row.get("name"))).doesNotContain("Seed");
            assertThat(metadata.getNameVi()).isNotBlank();
            assertThat(metadata.getNameEn()).isNotBlank();
            assertThat(metadata.getDescriptionVi()).isNotBlank();
            assertThat(metadata.getDescriptionEn()).isNotBlank();
            assertThat(metadata.getIngredients()).isNotEmpty();
            assertThat(metadata.getCuisineType()).isNotBlank();
            assertThat(metadata.getAllergens()).isNotEmpty();
        }

        MenuItemMetadata pho = metadataById("33000001-0001-0001-0001-000000000001");
        assertThat(pho.getNameVi()).isEqualTo("Phở Bò Tái");
        assertThat(pho.getIngredients()).contains("rice noodles", "beef", "fish sauce");

        MenuItemMetadata thaiTea = metadataById("35000002-0002-0002-0002-000000000002");
        assertThat(thaiTea.getNameEn()).isEqualTo("Thai Iced Milk Tea");
        assertThat(thaiTea.getCuisineType()).isEqualTo("thai");
        assertThat(thaiTea.getAllergens()).contains("dairy");
    }

    @Test
    void nearbySeedRestaurantsHaveHumanNamesAndMenuCuisineMatches() {
        Integer restaurantCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM restaurants WHERE CAST(id AS VARCHAR) LIKE '200000%'",
                Integer.class);
        Integer distinctNames = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT name) FROM restaurants WHERE CAST(id AS VARCHAR) LIKE '200000%'",
                Integer.class);
        assertThat(restaurantCount).isEqualTo(50);
        assertThat(distinctNames).isEqualTo(50);

        Integer genericNames = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM restaurants WHERE CAST(id AS VARCHAR) LIKE '200000%' "
                        + "AND (name LIKE '%Seed Kitchen%' OR description LIKE 'Seeded restaurant%')",
                Integer.class);
        assertThat(genericNames).isZero();

        for (Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT mi.name, mi.metadata, r.cuisine_type FROM menu_items mi "
                        + "JOIN restaurants r ON r.id = mi.restaurant_id "
                        + "WHERE CAST(r.id AS VARCHAR) LIKE '200000%'")) {
            assertThat(metadata(row).getCuisineType())
                    .isEqualTo(text(row.get("cuisine_type")).toLowerCase(Locale.ROOT));
        }
    }

    @Test
    void authoredSearchTextIsAccentNormalisedAndLowercased() {
        for (Map<String, Object> row : seededRows()) {
            String name = text(row.get("name"));
            String searchText = text(row.get("search_text"));
            assertThat(searchText).as("search_text for %s", name).isNotBlank();
            assertThat(searchText).as("search_text for %s must be lowercased", name)
                    .isEqualTo(searchText.toLowerCase(Locale.ROOT));
            assertThat(stripAccents(searchText))
                    .as("search_text for %s must not carry Vietnamese diacritics", name)
                    .isEqualTo(searchText);
        }
    }

    @Test
    void authoredSearchTextCarriesNameIngredientsAndCuisine() {
        Map<String, Object> row = rowById("c0c0c0c0-0001-0001-0001-c0c0c0c0c001");
        String searchText = text(row.get("search_text"));

        assertThat(searchText).contains("pho tai", "rare beef");
        assertThat(searchText).contains("fish sauce", "rice noodles");
        assertThat(searchText).contains("vietnamese");
        assertThat(searchText).contains("high-protein");
    }

    @Test
    void metadataAndSearchTextCarryNoVolatileFields() {
        for (Map<String, Object> row : seededRows()) {
            String metadataJson = text(row.get("metadata"));
            assertThat(metadataJson)
                    .as("metadata for %s must not embed volatile values", row.get("name"))
                    .doesNotContain("\"price\"", "\"rating\"", "\"available\"", "\"openState\"",
                            "\"distance\"");
        }
    }

    /**
     * Seeded rows only: other integration tests create menu items through the API, and those
     * rows legitimately carry no authored metadata. Selection is by known seed ids or the V20
     * restaurant id range, so this test does not depend on execution order.
     */
    private List<Map<String, Object>> seededRows() {
        return jdbcTemplate.queryForList(
                "SELECT id, name, metadata, search_text FROM menu_items "
                        + "WHERE id IN (" + placeholders(AUTHORED_IDS.size()) + ") "
                        + "OR restaurant_id IN (SELECT id FROM restaurants "
                        + "WHERE CAST(id AS VARCHAR) LIKE '200000%')",
                AUTHORED_IDS.toArray());
    }

    private static String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }

    @Test
    void noSeededRowWasLeftWithAnEmptyMetadataBlob() {
        Integer emptyBlobs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM menu_items WHERE metadata = '{}' OR metadata = ''",
                Integer.class);
        assertThat(emptyBlobs).isZero();
    }

    private Map<String, Object> rowById(String id) {
        return jdbcTemplate.queryForMap(
                "SELECT id, name, metadata, search_text FROM menu_items WHERE id = ?", id);
    }

    private MenuItemMetadata metadataById(String id) {
        MenuItemMetadata metadata = metadata(rowById(id));
        assertThat(metadata).as("metadata for %s", id).isNotNull();
        return metadata;
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Clob clob) {
            try {
                return clob.getSubString(1, (int) clob.length());
            } catch (Exception ex) {
                throw new AssertionError("could not read Clob column", ex);
            }
        }
        return value.toString();
    }

    private static MenuItemMetadata metadata(Map<String, Object> row) {
        String json = text(row.get("metadata"));
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readValue(json, MenuItemMetadata.class);
        } catch (Exception ex) {
            throw new AssertionError("metadata for " + text(row.get("name")) + " is not valid JSON: " + json, ex);
        }
    }

    private static String stripAccents(String text) {
        String decomposed = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return decomposed.replace('đ', 'd');
    }
}
