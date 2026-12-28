package com.foodya.backend.evaluation.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.constants.IntegrationKeyCatalog;
import com.foodya.backend.application.dto.AiPreviousTurn;
import com.foodya.backend.application.dto.AiRetrievalCandidate;
import com.foodya.backend.application.dto.AiRetrievalRequest;
import com.foodya.backend.application.ports.in.AiRetrievalUseCase;
import com.foodya.backend.application.ports.out.AiCatalogIndexPort;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import com.foodya.backend.infrastructure.adapter.integration.AiEmbeddingAdapter;
import com.foodya.backend.infrastructure.config.ApiSecretsProvider;
import com.foodya.backend.infrastructure.integration.GoogleAiStudioClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RAG evaluation harness (#17).
 *
 * <p>Runs the shipped retrieval seam ({@link AiRetrievalUseCase}) against a real PostgreSQL with
 * pgvector. The embedded H2 profile cannot execute the vector or trigram paths, which is exactly
 * where retrieval quality lives, so this suite is Testcontainers-only and excluded from the
 * default build. Run it with {@code mvn -Prag-eval test} (see README / ticket #17).
 *
 * <p>The catalog is loaded from {@code src/test/resources/rag/eval-catalog.json} and indexed
 * through the production {@link AiCatalogIndexPort}. Each of the 80 golden queries is retrieved
 * twice — once with diacritics and once stripped — and the results are written to
 * {@code target/rag-eval/report.json}.
 *
 * <p>Two configurations are measured: the shipped default (vector only) and the opt-in hybrid
 * lexical + reciprocal-rank-fusion path. No production behaviour is modified to improve a score.
 */
@Tag("rag-eval")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RagEvaluationHarnessTests {

    private static final Path GOLDEN_SET_PATH = Path.of("src", "test", "resources", "rag", "golden-set.json");
    private static final Path EVAL_CATALOG_PATH = Path.of("src", "test", "resources", "rag", "eval-catalog.json");
    private static final int WARMUP_CALLS = 5;
    private static final String HYBRID_FLAG_KEY = "ai.chat.hybrid_search.enabled";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(
                    org.testcontainers.utility.DockerImageName
                            .parse("docker.io/pgvector/pgvector:pg16")
                            .asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        // Spring resolves dynamic properties while building the context, which can run before
        // the Testcontainers JUnit extension starts @Container fields. Starting idempotently
        // here keeps the datasource URL available regardless of extension ordering.
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
        }
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private MenuItemPort menuItemPort;
    @Autowired
    private RestaurantPort restaurantPort;
    @Autowired
    private GeoPort geoPort;
    @Autowired
    private AiCatalogIndexPort catalogIndex;
    @Autowired
    private AiCatalogVectorPort catalogVectorPort;
    @Autowired
    private AiRetrievalUseCase retrievalUseCase;
    @Autowired
    private AiEmbeddingPort embeddingPort;

    private final Map<UUID, EvalIntent.ItemFacts> factsById = new LinkedHashMap<>();

    @BeforeAll
    void seedAndIndexCatalog() throws Exception {
        EvalCatalog catalog = EvalCatalog.load(EVAL_CATALOG_PATH);
        seedCatalog(catalog);
        catalogIndex.rebuild();

        assertThat(catalogVectorPort.countChunks())
                .as("every available seeded menu item must be indexed exactly once")
                .isEqualTo(catalog.availableItemCount());
    }

    @Test
    void measuresRetrievalQualityAgainstTheGoldenSet() throws Exception {
        GoldenSet goldenSet = GoldenSet.load(GOLDEN_SET_PATH);
        EvalCatalog catalog = EvalCatalog.load(EVAL_CATALOG_PATH);
        assertGoldenSetIsWellFormed(goldenSet, catalog);

        List<EvalReportWriter.ConfigurationResult> configurations = new ArrayList<>();
        configurations.add(runConfiguration("vector-only", false, goldenSet));
        configurations.add(runConfiguration("hybrid-rrf", true, goldenSet));

        int depth = configurations.stream()
                .flatMap(configuration -> configuration.variants().stream())
                .mapToInt(variant -> variant.returnedNames().size())
                .max()
                .orElse(0);
        EvalReportWriter.write(
                EvalReportWriter.DEFAULT_REPORT_PATH,
                embeddingMode(),
                depth,
                WARMUP_CALLS,
                catalog.restaurants().size(),
                catalog.itemCount(),
                (int) catalogVectorPort.countChunks(),
                goldenSet,
                configurations);

        Path report = EvalReportWriter.DEFAULT_REPORT_PATH;
        assertThat(Files.exists(report)).as("report written to %s", report.toAbsolutePath()).isTrue();
        assertThat(Files.size(report)).isPositive();

        for (EvalReportWriter.ConfigurationResult configuration : configurations) {
            assertThat(configuration.variants())
                    .as("every query must run in both diacritic variants for %s", configuration.name())
                    .hasSize(goldenSet.variantCount());
            assertThat(EvalMetrics.forbiddenViolations(configuration.variants(),
                    EvalReportWriter.forbiddenByQueryId(goldenSet)))
                    .as("forbidden items in %s", configuration.name()).isZero();
            assertThat(configuration.variants()).allSatisfy(variant ->
                    assertThat(variant.returnedNames()).hasSizeLessThanOrEqualTo(10));
            if (Boolean.getBoolean("foodya.eval.enforceRanking")) {
                assertThat(EvalMetrics.meanRecallAt10(configuration.variants())).isGreaterThanOrEqualTo(0.80);
                assertThat(EvalMetrics.meanMrrAt10(configuration.variants())).isGreaterThanOrEqualTo(0.70);
            }
        }
    }

    private EvalReportWriter.ConfigurationResult runConfiguration(String name,
                                                                 boolean hybrid,
                                                                 GoldenSet goldenSet) {
        configureHybridSearch(hybrid);

        for (int index = 0; index < WARMUP_CALLS && index < goldenSet.queries().size(); index++) {
            GoldenSet.GoldenQuery query = goldenSet.queries().get(index);
            retrievalUseCase.retrieve(new AiRetrievalRequest(
                    query.query(), null, null, query.conversationContext()));
        }

        List<EvalMetrics.VariantResult> variants = new ArrayList<>(goldenSet.variantCount());
        for (GoldenSet.GoldenQuery query : goldenSet.queries()) {
            variants.add(runVariant(query, "accented", query.query()));
            variants.add(runVariant(query, "plain", query.queryPlain()));
        }
        return new EvalReportWriter.ConfigurationResult(name, variants);
    }

    // The fixtures encode the prior response as comma-separated catalog names. Production
    // reads the equivalent IDs from the signed-in customer's persisted retrieval trace.
    private AiPreviousTurn previousTurn(String context) {
        if (context == null || !context.startsWith("Q: ") || !context.contains(" | A: ")) return null;
        int split = context.indexOf(" | A: ");
        List<UUID> ids = new ArrayList<>();
        for (String name : context.substring(split + 6).split(", ")) {
            factsById.values().stream().filter(item -> item.name().equals(name))
                    .map(EvalIntent.ItemFacts::id).findFirst().ifPresent(ids::add);
        }
        return new AiPreviousTurn(context.substring(3, split), ids);
    }

    private EvalMetrics.VariantResult runVariant(GoldenSet.GoldenQuery query, String variant, String prompt) {
        long started = System.nanoTime();
        List<AiRetrievalCandidate> candidates = retrievalUseCase.retrieve(
                new AiRetrievalRequest(prompt, null, null, query.conversationContext(), previousTurn(query.conversationContext())));
        long latencyMillis = (System.nanoTime() - started) / 1_000_000L;

        List<String> returnedNames = new ArrayList<>(candidates.size());
        int groundedValid = 0;
        for (AiRetrievalCandidate candidate : candidates) {
            EvalIntent.ItemFacts facts = factsById.get(candidate.menuItemId());
            if (facts == null) {
                // An identifier outside the seeded catalog: never grounded, reported as such.
                returnedNames.add("<unknown:" + candidate.menuItemId() + ">");
                continue;
            }
            returnedNames.add(facts.name());
            if (EvalIntent.satisfies(query.expectedIntent(), facts)) {
                groundedValid++;
            }
        }

        return new EvalMetrics.VariantResult(
                query.id(),
                query.category(),
                variant,
                prompt,
                query.expectItemNames(),
                returnedNames,
                groundedValid,
                EvalIntent.hasCheckableIntent(query.expectedIntent()),
                latencyMillis);
    }

    private void assertGoldenSetIsWellFormed(GoldenSet goldenSet, EvalCatalog catalog) {
        assertThat(goldenSet.queries()).hasSize(80);
        assertThat(goldenSet.variantCount()).isEqualTo(160);
        assertThat(goldenSet.coverage()).containsEntry("total", 80).containsEntry("variants", 160);

        List<String> catalogNames = catalog.itemNames();
        assertThat(catalogNames).doesNotHaveDuplicates();
        int twinDiffers = 0;

        for (GoldenSet.GoldenQuery query : goldenSet.queries()) {
            assertThat(query.query()).as("query text for %s", query.id()).isNotBlank();
            assertThat(query.queryPlain()).as("diacritic-stripped twin for %s", query.id()).isNotBlank();
            assertThat(query.queryPlain())
                    .as("twin is exactly the diacritic-stripped query for %s", query.id())
                    .isEqualTo(stripDiacritics(query.query()));
            if (!query.queryPlain().equals(query.query())) {
                twinDiffers++;
            }
            for (String name : query.expectItemNames()) {
                assertThat(catalogNames).as("expected item %s of %s exists in the catalog", name, query.id())
                        .contains(name);
            }
            for (String name : query.forbidItemNames()) {
                assertThat(catalogNames).as("forbidden item %s of %s exists in the catalog", name, query.id())
                        .contains(name);
            }
        }
        assertThat(twinDiffers).as("most queries must actually exercise diacritic stripping").isGreaterThan(70);
    }

    private static String stripDiacritics(String text) {
        return java.text.Normalizer.normalize(text.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd');
    }

    private void seedCatalog(EvalCatalog catalog) {
        jdbcTemplate.execute("TRUNCATE TABLE users, restaurants, menu_categories, menu_items, "
                + "ai_catalog_chunks RESTART IDENTITY CASCADE");

        UUID ownerId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, username, email, phone_number, full_name, role, status, "
                        + "password_hash, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'MERCHANT', 'ACTIVE', ?, now(), now())",
                ownerId, "rag-eval-owner", "rag-eval@example.test", "0000000000", "RAG Eval Owner", "x");

        for (EvalCatalog.EvalRestaurant evalRestaurant : catalog.restaurants()) {
            Restaurant restaurant = new Restaurant();
            restaurant.setOwnerUserId(ownerId);
            restaurant.setName(evalRestaurant.name());
            restaurant.setCuisineType(evalRestaurant.cuisineType());
            restaurant.setCuisineTypes(List.of(evalRestaurant.cuisineType()));
            restaurant.setAddressLine("Eval address");
            restaurant.setLatitude(BigDecimal.valueOf(evalRestaurant.latitude()));
            restaurant.setLongitude(BigDecimal.valueOf(evalRestaurant.longitude()));
            restaurant.setH3IndexRes9(geoPort.h3Res9(evalRestaurant.latitude(), evalRestaurant.longitude()));
            restaurant.setAvgRating(BigDecimal.valueOf(evalRestaurant.avgRating()));
            restaurant.setStatus(RestaurantStatus.ACTIVE);
            restaurant.setOpen(evalRestaurant.open());
            restaurant.setMaxDeliveryKm(BigDecimal.valueOf(10));
            Restaurant savedRestaurant = restaurantPort.save(restaurant);

            UUID categoryId = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO menu_categories (id, restaurant_id, name, sort_order, is_active, "
                            + "created_at, updated_at) VALUES (?, ?, 'Thực đơn', 0, TRUE, now(), now())",
                    categoryId, savedRestaurant.getId());

            for (EvalCatalog.EvalMenuItem evalItem : evalRestaurant.items()) {
                MenuItem item = new MenuItem();
                item.setRestaurantId(savedRestaurant.getId());
                item.setCategoryId(categoryId);
                item.setName(evalItem.name());
                item.setDescription(evalItem.description());
                item.setPrice(BigDecimal.valueOf(evalItem.price()));
                item.setActive(true);
                item.setAvailable(evalItem.available());
                item.setMetadata(metadataFor(evalRestaurant, evalItem));
                MenuItem savedItem = menuItemPort.save(item);

                EvalIntent.ItemFacts facts = new EvalIntent.ItemFacts(
                        savedItem.getId(),
                        savedItem.getName(),
                        evalRestaurant.name(),
                        evalRestaurant.cuisineType(),
                        savedItem.getPrice(),
                        EvalIntent.isVegetarian(evalItem.name(), evalItem.description()),
                        EvalIntent.isSpicy(evalItem.name(), evalItem.description()),
                        EvalIntent.allergens(evalItem.name(), evalItem.description()));
                factsById.put(savedItem.getId(), facts);
            }
        }

        // The lexical path reads menu_items.search_text. Migration V38 backfills it for rows that
        // existed when it ran; mirror that backfill for the freshly seeded rows.
        jdbcTemplate.update(
                "UPDATE menu_items SET search_text = lower(coalesce(name, '') || ' ' || coalesce(description, '')) "
                        + "WHERE search_text IS NULL");
    }

    private MenuItemMetadata metadataFor(EvalCatalog.EvalRestaurant restaurant,
                                         EvalCatalog.EvalMenuItem item) {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setNameVi(item.name());
        metadata.setDescriptionVi(item.description());
        metadata.setCuisineType(restaurant.cuisineType());
        metadata.setAllergens(EvalIntent.allergens(item.name(), item.description()));
        metadata.setDietaryTags(EvalIntent.isVegetarian(item.name(), item.description())
                ? List.of("vegetarian")
                : List.of());
        metadata.setSpicyLevel(EvalIntent.isSpicy(item.name(), item.description()) ? 2 : 0);
        return metadata;
    }

    private void configureHybridSearch(boolean enabled) {
        if (!enabled) {
            jdbcTemplate.update("DELETE FROM system_parameters WHERE param_key = ?", HYBRID_FLAG_KEY);
            return;
        }
        jdbcTemplate.update(
                "INSERT INTO system_parameters (param_key, value_type, param_value, runtime_applicable, "
                        + "version, description, updated_by_actor, updated_at) "
                        + "VALUES (?, 'BOOLEAN', 'true', TRUE, 1, 'rag-eval harness', 'rag-eval', now()) "
                        + "ON CONFLICT (param_key) DO UPDATE SET param_value = 'true', updated_at = now()",
                HYBRID_FLAG_KEY);
    }

    private String embeddingMode() {
        return embeddingPort instanceof DeterministicLocalEmbedding
                ? DeterministicLocalEmbedding.MODE
                : "google-gemini-embedding-001";
    }

    /**
     * The default embedding backend is deterministic and offline. Set
     * {@code FOODYA_EVAL_EMBEDDING=google} with a provider key to measure the real model; the
     * report records which backend produced the numbers.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class EvalEmbeddingConfiguration {

        @Bean
        @Primary
        AiEmbeddingPort evalEmbeddingPort(ApiSecretsProvider apiSecretsProvider, ObjectMapper objectMapper) {
            String requested = System.getenv().getOrDefault("FOODYA_EVAL_EMBEDDING", "deterministic");
            boolean keyPresent = apiSecretsProvider
                    .get(IntegrationKeyCatalog.GOOGLE_AI_STUDIO_API_KEY)
                    .filter(value -> !value.isBlank())
                    .isPresent();
            if ("google".equalsIgnoreCase(requested) && keyPresent) {
                return new AiEmbeddingAdapter(new GoogleAiStudioClient(
                        apiSecretsProvider, objectMapper, "gemini-2.5-flash"));
            }
            return new DeterministicLocalEmbedding();
        }
    }
}
