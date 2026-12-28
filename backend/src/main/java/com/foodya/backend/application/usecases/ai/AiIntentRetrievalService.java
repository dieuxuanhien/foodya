package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogLexicalHit;
import com.foodya.backend.application.dto.AiCatalogSearchQuery;
import com.foodya.backend.application.dto.AiCatalogVectorHit;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.dto.AiRelaxationTrace;
import com.foodya.backend.application.dto.AiRetrievalCandidate;
import com.foodya.backend.application.dto.AiRetrievalQuery;
import com.foodya.backend.application.dto.AiRetrievalResult;
import com.foodya.backend.application.dto.MealTypePreference;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.dto.WeatherData;
import com.foodya.backend.application.ports.out.AiCatalogLexicalPort;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.application.ports.out.AiRetrievalPort;
import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.application.ports.out.SystemParameterPort;
import com.foodya.backend.application.usecases.WeatherCacheService;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.entities.SystemParameter;
import com.foodya.backend.domain.value_objects.RestaurantStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Intent parsing and deterministic candidate retrieval.
 *
 * <p>Owns the Vietnamese prompt intent rules (budget, rating, spiciness, diet, people count),
 * the active-catalog snapshot, the delivery-radius filter and the deterministic rule scorer.
 * The rule scorer is the fallback ranking path and is intentionally unchanged.
 */
public class AiIntentRetrievalService implements AiRetrievalPort {

    private static final int TOP_K_RECOMMENDATIONS = 5;
    private static final Map<String, String> TEENCODE = Map.ofEntries(
            Map.entry("hok", "khong"),
            Map.entry("ko", "khong"),
            Map.entry("k", "khong"),
            Map.entry("nhiu", "nhieu"),
            Map.entry("j", "gi"),
            Map.entry("dc", "duoc"),
            Map.entry("vs", "voi"),
            Map.entry("ntn", "nhu the nao"),
            Map.entry("2ng", "2 nguoi"),
            Map.entry("3ng", "3 nguoi"),
            Map.entry("4ng", "4 nguoi")
    );

    private static final int RAG_TOP_K = 40;
    private static final int DEFAULT_MAX_SHIPPING_KM = 15;
    private static final int DEFAULT_RRF_CONSTANT = 10;
    static final String HYBRID_SEARCH_FLAG = "ai.retrieval.hybrid_search.enabled";
    static final String FUSION_CONSTANT_KEY = "ai.retrieval.fusion_constant";
    private static final Pattern TOKEN_SPLITTER = Pattern.compile("[^\\p{L}\\p{Nd}]+");

    private static final Set<String> NEARBY_HINTS = Set.of("near", "nearby", "gan", "quanhday", "nhahanggan", "restaurantnear");
    private static final Set<String> SPICY_HINTS = Set.of("cay", "spicy", "hot", "chili", "ot", "sate");
    private static final Set<String> NOT_SPICY_HINTS = Set.of("khongcay", "itcay", "notspicy", "mild");
    private static final Set<String> WARM_HINTS = Set.of("nong", "am", "warm", "hot", "soup", "nuoc", "broth");
    private static final Set<String> COLD_HINTS = Set.of("cold", "iced", "lanh", "mat", "salad", "ice");
    private static final Set<String> VEGETARIAN_HINTS = Set.of("chay", "vegetarian", "vegan", "plantbased", "dauhu", "tofu");
    private static final Set<String> NON_VEGETARIAN_HINTS = Set.of("man", "thit", "haisan", "meat", "seafood", "beef", "chicken", "pork");
    private static final Set<String> PROTEIN_HINTS = Set.of("bo", "beef", "ga", "chicken", "heo", "pork", "hai", "seafood", "tom", "shrimp", "ca", "fish", "tofu");
    /**
     * Negated dietary requests. Vietnamese negation is "không" + noun; the phrase is matched on
     * word boundaries so "không các món" never reads as "no fish" (ca). Without this the noun
     * would be parsed as a *required* protein, which is how "đồ ăn không hải sản" used to return
     * nothing at all.
     */
    private static final Map<String, String> NEGATED_PROTEIN_HINTS = Map.ofEntries(
            Map.entry("khong hai san", "seafood"),
            Map.entry("khong do bien", "seafood"),
            Map.entry("khong tom", "shrimp"),
            Map.entry("khong cua", "crab"),
            Map.entry("khong muc", "squid"),
            Map.entry("khong ca", "fish"),
            Map.entry("khong thit", "meat"),
            Map.entry("khong bo", "beef"),
            Map.entry("khong heo", "pork"),
            Map.entry("khong lon", "pork"),
            Map.entry("khong ga", "chicken"),
            Map.entry("no seafood", "seafood"),
            Map.entry("without seafood", "seafood"),
            Map.entry("no meat", "meat")
    );
    /** Category to the Vietnamese/English tokens that identify it in an item's text. */
    private static final Map<String, Set<String>> PROTEIN_TOKENS_BY_CATEGORY = Map.ofEntries(
            Map.entry("seafood", Set.of("hai", "seafood", "tom", "shrimp", "ca", "fish", "cua", "crab", "muc", "squid")),
            Map.entry("fish", Set.of("ca", "fish")),
            Map.entry("shrimp", Set.of("tom", "shrimp")),
            Map.entry("crab", Set.of("cua", "crab")),
            Map.entry("squid", Set.of("muc", "squid")),
            Map.entry("meat", Set.of("thit", "meat", "bo", "beef", "heo", "pork", "ga", "chicken")),
            Map.entry("beef", Set.of("bo", "beef")),
            Map.entry("pork", Set.of("heo", "pork", "lon")),
            Map.entry("chicken", Set.of("ga", "chicken"))
    );
    private static final Set<String> SNACK_HINTS = Set.of("anvat", "snack", "starter", "light");
    private static final Set<String> MAIN_MEAL_HINTS = Set.of("anchinh", "main", "meal", "com", "bun", "pho", "noodle", "rice");
    private static final Set<String> FAST_FOOD_HINTS = Set.of("fastfood", "fast", "burger", "pizza", "fries", "fried", "garan");
    private static final Set<String> BUDGET_HINTS = Set.of("gia re", "re", "budget", "tiet kiem", "cheap");
    private static final Set<String> TOTAL_BUDGET_HINTS = Set.of("tong", "ca nhom", "all in", "allin", "overall");
    private static final Pattern PRICE_RANGE_PATTERN = Pattern.compile("(?:tu|from)\\s*(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?\\s*(?:den|toi|to|-)\\s*(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?");
    private static final Pattern PRICE_RANGE_GENERIC_PATTERN = Pattern.compile("(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?\\s*(?:-|den|toi|to)\\s*(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?");
    private static final Pattern PRICE_MAX_PATTERN = Pattern.compile("(?:duoi|toi da|max|khong qua|under|<=)\\s*(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?");
    private static final Pattern PRICE_MIN_PATTERN = Pattern.compile("(?:tren|toi thieu|min|over|>=)\\s*(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?");
    private static final Pattern PRICE_APPROX_PATTERN = Pattern.compile("(?:tam|khoang|around|about)\\s*(\\d[\\d\\.,]*)\\s*(k|nghin|tr|m|vnd)?");
    private static final Pattern RATING_MIN_PATTERN = Pattern.compile("(?:rating|danh gia|danhgia|sao)\\s*(?:tu|>=|tren|toi thieu|min|tro len)?\\s*(\\d(?:[\\.,]\\d)?)");
    private static final Pattern RATING_MIN_SUFFIX_PATTERN = Pattern.compile("(\\d(?:[\\.,]\\d)?)\\s*(?:sao|star)\\s*(?:tro len|or more|\\+)");
    private static final Pattern PEOPLE_COUNT_PATTERN = Pattern.compile("(?:cho|for)\\s*(\\d{1,2})\\s*(?:nguoi|people|person)");
    private static final Pattern SHORT_PEOPLE_COUNT = Pattern.compile("\\b(\\d{1,2})ng\\b");
    private static final BigDecimal CHEAP_PRICE_MAX = BigDecimal.valueOf(60000);

    private final MenuItemPort menuItemPort;
    private final RestaurantPort restaurantPort;
    private final SystemParameterPort systemParameterPort;
    private final GeoPort geoPort;
    private final WeatherCacheService weatherCacheService;
    private final AiEmbeddingPort aiEmbeddingPort;
    private final AiCatalogVectorPort aiCatalogVectorPort;
    private final AiCatalogLexicalPort aiCatalogLexicalPort;

    public AiIntentRetrievalService(MenuItemPort menuItemPort,
                                    RestaurantPort restaurantPort,
                                    SystemParameterPort systemParameterPort,
                                    GeoPort geoPort,
                                    WeatherCacheService weatherCacheService,
                                    AiEmbeddingPort aiEmbeddingPort,
                                    AiCatalogVectorPort aiCatalogVectorPort,
                                    AiCatalogLexicalPort aiCatalogLexicalPort) {
        this.menuItemPort = menuItemPort;
        this.restaurantPort = restaurantPort;
        this.systemParameterPort = systemParameterPort;
        this.geoPort = geoPort;
        this.weatherCacheService = weatherCacheService;
        this.aiEmbeddingPort = aiEmbeddingPort;
        this.aiCatalogVectorPort = aiCatalogVectorPort;
        this.aiCatalogLexicalPort = aiCatalogLexicalPort;
    }

    @Override
    public RecommendationIntent parseIntent(String prompt) {
        List<String> tokens = tokenize(prompt);
        String rawIntentText = normalizeForIntent(prompt);
        String normalizedPrompt = normalizeForSearch(prompt);
        Set<String> tokenSet = tokens.stream().map(AiIntentRetrievalService::normalizeForSearch).collect(HashSet::new, Set::add, Set::addAll);

        boolean nearby = containsAny(normalizedPrompt, NEARBY_HINTS) || containsAny(tokenSet, NEARBY_HINTS);
        boolean notSpicy = containsAny(normalizedPrompt, NOT_SPICY_HINTS);
        boolean spicy = !notSpicy && containsAny(normalizedPrompt, SPICY_HINTS);
        Boolean warmPreference = null;
        if (containsAny(normalizedPrompt, WARM_HINTS)) {
            warmPreference = true;
        }
        if (containsAny(normalizedPrompt, COLD_HINTS)) {
            warmPreference = false;
        }

        boolean vegetarian = containsAny(normalizedPrompt, VEGETARIAN_HINTS);

        Set<String> proteins = new HashSet<>();
        for (String token : tokenSet) {
            if (PROTEIN_HINTS.contains(token)) {
                proteins.add(token);
            }
        }

        // "không hải sản" must not be read as "wants seafood". Detect the negated phrase, drop
        // its tokens from the positive set, and carry the exclusion into the hard filter.
        Set<String> excludedProteins = extractExcludedProteins(rawIntentText);
        if (!excludedProteins.isEmpty()) {
            proteins.removeIf(proteinTokensFor(excludedProteins)::contains);
        }

        MealTypePreference mealType = MealTypePreference.ANY;
        if (containsAny(normalizedPrompt, SNACK_HINTS)) {
            mealType = MealTypePreference.SNACK;
        } else if (containsAny(normalizedPrompt, MAIN_MEAL_HINTS)) {
            mealType = MealTypePreference.MAIN;
        } else if (containsAny(normalizedPrompt, FAST_FOOD_HINTS)) {
            mealType = MealTypePreference.FAST_FOOD;
        }

        PriceRange budget = extractPriceRange(rawIntentText);
        if (budget == null && containsAny(rawIntentText, BUDGET_HINTS)) {
            budget = new PriceRange(null, CHEAP_PRICE_MAX);
        }

        Integer peopleCount = extractPeopleCount(rawIntentText);
        if (budget != null && peopleCount != null && peopleCount > 1 && !containsAny(rawIntentText, TOTAL_BUDGET_HINTS)) {
            budget = new PriceRange(
                    budget.minPrice() == null ? null : budget.minPrice().divide(BigDecimal.valueOf(peopleCount), 0, RoundingMode.HALF_UP),
                    budget.maxPrice() == null ? null : budget.maxPrice().divide(BigDecimal.valueOf(peopleCount), 0, RoundingMode.HALF_UP)
            );
        }

        // A standalone group size ("4ng") does not imply that the price is a group total.
        if (peopleCount == null) {
            Matcher shorthand = SHORT_PEOPLE_COUNT.matcher(rawIntentText);
            if (shorthand.find()) peopleCount = Integer.parseInt(shorthand.group(1));
        }
        BigDecimal minRestaurantRating = extractMinRating(rawIntentText);

        BigDecimal minPrice = budget == null ? null : budget.minPrice();
        BigDecimal maxPrice = budget == null ? null : budget.maxPrice();

        return new RecommendationIntent(nearby,
                spicy,
                notSpicy,
                vegetarian,
                proteins,
                excludedProteins,
                warmPreference,
                mealType,
                minPrice,
                maxPrice,
                minRestaurantRating,
                peopleCount);
    }

    @Override
    public AiRetrievalResult retrieve(AiRetrievalQuery request) {
        String normalizedPrompt = request.prompt().trim();
        List<String> tokens = tokenize(normalizedPrompt);
        RecommendationIntent intent = request.intent();

        Map<UUID, Restaurant> activeRestaurants = activeRestaurantsById();
        Map<UUID, MenuItem> activeMenuItemsById = activeMenuItemsById(activeRestaurants.keySet());
        WeatherContext weather = resolveWeatherContext(request.lat(), request.lng());
        BigDecimal maxShippingDistanceKm = maxShippingDistanceKm();
        boolean locationProvided = request.lat() != null && request.lng() != null;
        Map<UUID, BigDecimal> distanceByRestaurant = computeDistanceByRestaurant(
                activeRestaurants,
                request.lat(),
                request.lng(),
                maxShippingDistanceKm
        );
        String loweredPrompt = normalizedPrompt.toLowerCase(Locale.ROOT);

        // Empty-result relaxation ladder. Fixed order: radius, rating floor, budget ceiling.
        // Cuisine carries no filter on the intent yet, so its slot is reserved. Allergens and
        // availability are never relaxed — they are safety and orderability constraints, not
        // preferences, and dropping them would either poison a customer or recommend a closed
        // kitchen. Every step actually dropped is recorded for the response trace.
        List<String> relaxedSteps = new ArrayList<>();
        // What the customer actually asked for, kept separate from what the ladder later
        // dropped: the no-match reply must never blame a budget that was never stated.
        List<String> statedConstraints = statedConstraints(intent);
        RecommendationIntent effectiveIntent = intent;
        boolean applyRadius = true;
        boolean applyRating = true;
        boolean applyBudget = true;
        List<ScoredMenuItem> ranked;

        while (true) {
            RecommendationIntent currentIntent = effectiveIntent;
            Map<UUID, Double> vectorSimilarityByMenuItem = retrieveVectorSimilarity(
                    normalizedPrompt,
                    currentIntent,
                    request.lat(),
                    request.lng(),
                    maxShippingDistanceKm,
                    activeRestaurants,
                    activeMenuItemsById,
                    request.excludedAllergens(),
                    applyRadius
            );

            // Hybrid search is opt-in: the flag defaults off so the evaluation harness can
            // measure lexical + fusion against the vector-only baseline before it ships.
            List<UUID> lexicalRankedIds = List.of();
            Map<UUID, Double> fusionScore = Map.of();
            if (hybridSearchEnabled()) {
                List<UUID> lexicalIds = retrieveLexicalIds(
                        normalizedPrompt,
                        currentIntent,
                        request.lat(),
                        request.lng(),
                        maxShippingDistanceKm,
                        activeMenuItemsById,
                        request.excludedAllergens());
                lexicalRankedIds = lexicalIds;
                if (!lexicalIds.isEmpty() || !vectorSimilarityByMenuItem.isEmpty()) {
                    fusionScore = ReciprocalRankFusion.fuse(
                            new ArrayList<>(vectorSimilarityByMenuItem.keySet()),
                            lexicalIds,
                            rrfConstant());
                }
            }
            final Map<UUID, Double> fusionScoreByMenuItem = fusionScore;

            List<MenuItem> candidateItems = resolveCandidateItems(
                    tokens,
                    normalizedPrompt,
                    activeRestaurants,
                    activeMenuItemsById,
                    vectorSimilarityByMenuItem,
                    lexicalRankedIds,
                    distanceByRestaurant,
                    // Dropping the radius rung must also stop the distance gate in the
                    // candidate filter, otherwise the rung only widens the H3 clause while the
                    // in-memory filter still rejects every distant restaurant.
                    locationProvided && applyRadius,
                    currentIntent,
                    request.excludedAllergens()
            );
            ranked = candidateItems.stream()
                    .map(item -> new ScoredMenuItem(item, score(item,
                            tokens,
                            loweredPrompt,
                            activeRestaurants,
                            distanceByRestaurant,
                            vectorSimilarityByMenuItem,
                            fusionScoreByMenuItem,
                            currentIntent,
                            weather.signal())))
                    .sorted(Comparator.comparingInt(ScoredMenuItem::score).reversed()
                            .thenComparing(scored -> scored.item().getName()))
                    .limit(TOP_K_RECOMMENDATIONS)
                    .toList();

            if (!ranked.isEmpty()) {
                break;
            }
            if (applyRadius) {
                applyRadius = false;
                relaxedSteps.add("radius");
                continue;
            }
            if (applyRating) {
                applyRating = false;
                effectiveIntent = withoutRating(effectiveIntent);
                relaxedSteps.add("rating");
                continue;
            }
            if (applyBudget) {
                applyBudget = false;
                effectiveIntent = withoutBudget(effectiveIntent);
                relaxedSteps.add("budget");
                continue;
            }
            break;
        }

        List<AiRecommendationItemView> recommendations = new ArrayList<>();
        List<AiRetrievalCandidate> candidates = new ArrayList<>();

        for (ScoredMenuItem scored : ranked) {
            MenuItem item = scored.item();
            Restaurant restaurant = activeRestaurants.get(item.getRestaurantId());
            BigDecimal distanceKm = distanceByRestaurant.get(item.getRestaurantId());
            recommendations.add(new AiRecommendationItemView(
                    item.getId(),
                    item.getName(),
                    item.getRestaurantId(),
                    restaurant.getName(),
                    item.getPrice(),
                    distanceKm,
                    restaurant.getAvgRating(),
                    reason(item, loweredPrompt, distanceKm, restaurant.getAvgRating(), weather.signal(), effectiveIntent),
                    item.getMetadata() == null ? List.of() : item.getMetadata().getAllergens(),
                    item.getImageUrl()));
            candidates.add(new AiRetrievalCandidate(item.getId(), scored.score()));
        }

        return new AiRetrievalResult(
                recommendations,
                candidates,
                weather.summary(),
                weather.weatherH3IndexRes8(),
                maxShippingDistanceKm,
                new AiRelaxationTrace(relaxedSteps, ranked.isEmpty(), statedConstraints)
        );
    }

    private static List<String> statedConstraints(RecommendationIntent intent) {
        List<String> stated = new ArrayList<>();
        if (intent.minPrice() != null || intent.maxPrice() != null) {
            stated.add("budget");
        }
        if (intent.minRestaurantRating() != null) {
            stated.add("rating");
        }
        if (intent.nearbyRestaurantQuery()) {
            stated.add("radius");
        }
        if (intent.requireNotSpicy()
                || intent.requireVegetarian()
                || !intent.requiredProteins().isEmpty()
                || !intent.excludedProteins().isEmpty()) {
            stated.add("dietary");
        }
        return stated;
    }

    private static RecommendationIntent withoutRating(RecommendationIntent intent) {
        return new RecommendationIntent(
                intent.nearbyRestaurantQuery(),
                intent.preferSpicy(),
                intent.requireNotSpicy(),
                intent.requireVegetarian(),
                intent.requiredProteins(),
                intent.excludedProteins(),
                intent.requireWarm(),
                intent.mealTypePreference(),
                intent.minPrice(),
                intent.maxPrice(),
                null,
                intent.peopleCount());
    }

    private static RecommendationIntent withoutBudget(RecommendationIntent intent) {
        return new RecommendationIntent(
                intent.nearbyRestaurantQuery(),
                intent.preferSpicy(),
                intent.requireNotSpicy(),
                intent.requireVegetarian(),
                intent.requiredProteins(),
                intent.excludedProteins(),
                intent.requireWarm(),
                intent.mealTypePreference(),
                null,
                null,
                intent.minRestaurantRating(),
                intent.peopleCount());
    }

    private List<MenuItem> resolveCandidateItems(List<String> tokens,
                                                 String prompt,
                                                 Map<UUID, Restaurant> activeRestaurants,
                                                 Map<UUID, MenuItem> activeMenuItemsById,
                                                 Map<UUID, Double> vectorSimilarityByMenuItem,
                                                 List<UUID> lexicalRankedIds,
                                                 Map<UUID, BigDecimal> distanceByRestaurant,
                                                 boolean locationProvided,
                                                 RecommendationIntent intent,
                                                 Set<String> excludedAllergens) {
        Map<UUID, MenuItem> dedup = new LinkedHashMap<>();
        Collection<UUID> activeRestaurantIds = activeRestaurants.keySet();

        // Lexical hits must be able to introduce an item the vector top-K missed; otherwise an
        // exact dish name could still be absent from the fused candidate set.
        for (UUID lexicalId : lexicalRankedIds) {
            MenuItem item = activeMenuItemsById.get(lexicalId);
            if (item != null) {
                dedup.putIfAbsent(item.getId(), item);
            }
        }

        vectorSimilarityByMenuItem.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .forEach(entry -> {
                    MenuItem item = activeMenuItemsById.get(entry.getKey());
                    if (item != null) {
                        dedup.putIfAbsent(item.getId(), item);
                    }
                });

        // Name matching must be diacritic-insensitive: "pho" has to find "Phở". SQL LIKE is not,
        // which is why a phở query never surfaced a phở dish. The active catalog is already in
        // memory, so match there rather than issuing one accent-blind query per token.
        for (String token : tokens) {
            String normalizedToken = normalizeForSearch(token);
            if (normalizedToken.isEmpty()) {
                continue;
            }
            for (MenuItem item : activeMenuItemsById.values()) {
                if (normalizeForSearch(item.getName()).contains(normalizedToken)) {
                    dedup.putIfAbsent(item.getId(), item);
                }
            }
        }

        if (dedup.isEmpty()) {
            String normalizedPrompt = normalizeForSearch(prompt);
            if (!normalizedPrompt.isEmpty()) {
                for (MenuItem item : activeMenuItemsById.values()) {
                    if (normalizeForSearch(item.getName()).contains(normalizedPrompt)) {
                        dedup.putIfAbsent(item.getId(), item);
                    }
                }
            }
        }

        // No "whole catalog" fallback here: recommending arbitrary dishes for a turn that matched
        // nothing is exactly the hallucination this pipeline exists to prevent. An empty set is
        // the honest answer, and the relaxation ladder decides whether a preference can be
        // dropped before the caller is told there is no match.

        // When an allergen constraint is active the candidate universe is the whole safe
        // catalog, not just items whose name matched the turn. Otherwise a name match that is
        // then excluded for listing the allergen would suppress safe alternatives entirely.
        if (!excludedAllergens.isEmpty()) {
            for (MenuItem item : menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull()) {
                dedup.putIfAbsent(item.getId(), item);
            }
        }

        Set<String> excludedProteinTokens = proteinTokensFor(intent.excludedProteins());
        List<MenuItem> scoped = dedup.values().stream()
                .filter(MenuItem::isAvailable)
                .filter(item -> activeRestaurantIds.contains(item.getRestaurantId()))
                // Hard safety filter: unknown/empty allergen data is never safe. Applied to
                // every candidate path so no fallback can reintroduce an unsafe item.
                .filter(item -> !item.hasUnknownOrConflictingAllergens(excludedAllergens))
                // Negated dietary request ("no seafood") is a hard exclusion, not a preference.
                .filter(item -> excludedProteinTokens.isEmpty() || !hasAnyToken(item, excludedProteinTokens))
                .toList();

        List<MenuItem> strictMatched = scoped.stream()
                .filter(item -> !intent.requireNotSpicy() || !isLikelySpicy(item))
                .filter(item -> !intent.requireVegetarian() || isLikelyVegetarian(item))
                // Protein is a ranking signal, not a gate. Requiring the literal word excluded
                // "Phở Tái" from a "phở bò" search because the dish name never says "bò"; the
                // +9 protein bonus in score() still puts an explicit match first.
                .filter(item -> intent.requireWarm() == null || (intent.requireWarm() ? !isLikelyCold(item) : !isLikelyWarm(item)))
                .filter(item -> priceWithinIntent(item.getPrice(), intent))
                .filter(item -> restaurantMatchesRating(activeRestaurants.get(item.getRestaurantId()), intent))
                .filter(item -> !locationProvided || distanceByRestaurant.containsKey(item.getRestaurantId()))
                .toList();

        if (!strictMatched.isEmpty()) {
            return strictMatched;
        }

        if (intent.hasHardConstraints()) {
            List<MenuItem> broadened = menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull().stream()
                    .filter(item -> activeRestaurantIds.contains(item.getRestaurantId()))
                    .filter(item -> !item.hasUnknownOrConflictingAllergens(excludedAllergens))
                    .filter(item -> excludedProteinTokens.isEmpty() || !hasAnyToken(item, excludedProteinTokens))
                    .filter(item -> !locationProvided || distanceByRestaurant.containsKey(item.getRestaurantId()))
                    .filter(item -> !intent.requireNotSpicy() || !isLikelySpicy(item))
                    .filter(item -> !intent.requireVegetarian() || isLikelyVegetarian(item))
                    // Protein stays a ranking signal here too; see strictMatched above.
                    .filter(item -> intent.requireWarm() == null || (intent.requireWarm() ? !isLikelyCold(item) : !isLikelyWarm(item)))
                    .filter(item -> priceWithinIntent(item.getPrice(), intent))
                    .filter(item -> restaurantMatchesRating(activeRestaurants.get(item.getRestaurantId()), intent))
                    .toList();
            if (!broadened.isEmpty()) {
                return broadened;
            }
        }

        // Returning `scoped` here would hand back items that violate the very constraints the
        // ladder has not relaxed yet (a budget ceiling, for instance) while reporting that
        // nothing was relaxed. Empty is correct: the ladder will drop the next preference.
        return List.of();
    }

    private int score(MenuItem item,
                      List<String> tokens,
                      String loweredPrompt,
                      Map<UUID, Restaurant> activeRestaurants,
                      Map<UUID, BigDecimal> distanceByRestaurant,
                      Map<UUID, Double> vectorSimilarityByMenuItem,
                      Map<UUID, Double> fusionScoreByMenuItem,
                      RecommendationIntent intent,
                      WeatherSignal weatherSignal) {
        String searchBlob = " " + normalizeForLexical(item.getName() + " " + safe(item.getDescription())) + " ";
        int score = 0;
        for (String token : tokens) {
            // Word-bounded: a raw "bo" bonus on every "bowl" drowned out the actual dish name.
            String normalizedToken = normalizeForLexical(token);
            if (!normalizedToken.isEmpty() && searchBlob.contains(" " + normalizedToken + " ")) {
                score += 4;
            }
        }
        if (searchBlob.contains(normalizeForSearch(loweredPrompt))) {
            score += 8;
        }

        if (intent.requireNotSpicy() && !isLikelySpicy(item)) {
            score += 10;
        } else if (intent.preferSpicy() && isLikelySpicy(item)) {
            score += 10;
        }

        if (intent.requireVegetarian() && isLikelyVegetarian(item)) {
            score += 12;
        }

        if (!intent.requiredProteins().isEmpty() && hasAnyToken(item, intent.requiredProteins())) {
            score += 9;
        }

        if (priceWithinIntent(item.getPrice(), intent)) {
            score += 9;
        } else {
            score -= 12;
        }

        Double fusedScore = fusionScoreByMenuItem.get(item.getId());
        if (fusedScore != null) {
            // RRF scores are rank-based and small (roughly 0.03-0.18), so scale them to sit
            // alongside the deterministic bonuses. Fusion replaces the raw vector similarity
            // contribution whenever hybrid search is enabled.
            score += (int) Math.round(fusedScore * 100);
        } else {
            Double vectorSimilarity = vectorSimilarityByMenuItem.get(item.getId());
            if (vectorSimilarity != null) {
                score += (int) Math.round(vectorSimilarity * 35);
            }
        }

        if (intent.requireWarm() != null) {
            boolean warm = isLikelyWarm(item);
            if (intent.requireWarm() && warm) {
                score += 8;
            }
            if (!intent.requireWarm() && !warm) {
                score += 5;
            }
        }

        if (matchesMealType(intent, item)) {
            score += 5;
        }

        if (weatherSignal == WeatherSignal.RAINY || weatherSignal == WeatherSignal.COLD) {
            if (isLikelyWarm(item)) {
                score += 6;
            }
        } else if (weatherSignal == WeatherSignal.HOT) {
            if (isLikelyCold(item)) {
                score += 6;
            }
        }

        Restaurant restaurant = activeRestaurants.get(item.getRestaurantId());
        if (restaurantMatchesRating(restaurant, intent)) {
            score += 8;
        } else {
            score -= 10;
        }
        if (restaurant != null && restaurant.getAvgRating() != null) {
            score += restaurant.getAvgRating().multiply(BigDecimal.valueOf(2)).intValue();
        }

        BigDecimal distance = distanceByRestaurant.get(item.getRestaurantId());
        if (distance != null) {
            score += Math.max(0, 10 - distance.intValue());
        }
        return score;
    }

    private String reason(MenuItem item,
                          String loweredPrompt,
                          BigDecimal distanceKm,
                          BigDecimal restaurantRating,
                          WeatherSignal weatherSignal,
                          RecommendationIntent intent) {
        List<String> reasons = new ArrayList<>();
        String loweredName = item.getName().toLowerCase(Locale.ROOT);
        if (normalizeForSearch(loweredName).contains(normalizeForSearch(loweredPrompt))) {
            reasons.add("keyword match");
        }
        if (distanceKm != null) {
            reasons.add("nearby " + distanceKm.setScale(2, RoundingMode.HALF_UP) + " km");
        }
        if ((weatherSignal == WeatherSignal.RAINY || weatherSignal == WeatherSignal.COLD) && isLikelyWarm(item)) {
            reasons.add("fits cool or rainy weather");
        }
        if (weatherSignal == WeatherSignal.HOT && isLikelyCold(item)) {
            reasons.add("fits hot weather");
        }
        if (isLikelyVegetarian(item)) {
            reasons.add("vegetarian friendly");
        }
        if (priceWithinIntent(item.getPrice(), intent) && (intent.minPrice() != null || intent.maxPrice() != null)) {
            reasons.add("fits your budget");
        }
        if (intent.minRestaurantRating() != null
                && restaurantRating != null
                && restaurantRating.compareTo(intent.minRestaurantRating()) >= 0) {
            reasons.add("meets your rating threshold");
        }
        if (reasons.isEmpty()) {
            reasons.add("relevant internal option");
        }
        return String.join(", ", reasons);
    }

    private Map<UUID, Restaurant> activeRestaurantsById() {
        return restaurantPort.findAll().stream()
                .filter(restaurant -> restaurant.getStatus() == RestaurantStatus.ACTIVE)
                .collect(LinkedHashMap::new, (map, restaurant) -> map.put(restaurant.getId(), restaurant), Map::putAll);
    }

    private Map<UUID, MenuItem> activeMenuItemsById(Collection<UUID> activeRestaurantIds) {
        Map<UUID, MenuItem> result = new LinkedHashMap<>();
        for (MenuItem item : menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull()) {
            if (activeRestaurantIds.contains(item.getRestaurantId())) {
                result.put(item.getId(), item);
            }
        }
        return result;
    }

    private Map<UUID, Double> retrieveVectorSimilarity(String prompt,
                                                       RecommendationIntent intent,
                                                       BigDecimal lat,
                                                       BigDecimal lng,
                                                       BigDecimal maxShippingDistanceKm,
                                                       Map<UUID, Restaurant> activeRestaurants,
                                                       Map<UUID, MenuItem> activeMenuItemsById,
                                                       Set<String> excludedAllergens,
                                                       boolean applyRadius) {
        if (!aiCatalogVectorPort.isReady()) {
            return Map.of();
        }

        try {
            // The embedded text is the CURRENT TURN ONLY. Conversation history feeds intent
            // extraction, never the embedding — history concatenated into the query drifts
            // follow-up turns toward the previous topic.
            List<Double> queryEmbedding = aiEmbeddingPort.embedText(prompt, AiEmbeddingTaskType.QUERY);
            if (queryEmbedding.isEmpty()) {
                return Map.of();
            }

            Set<String> h3Cells = applyRadius
                    ? deliveryRadiusCells(lat, lng, maxShippingDistanceKm)
                    : Set.of();
            // Allergens are a hard safety constraint, never a ranking signal. They are applied
            // in SQL (unknown/empty data is excluded too) and are never relaxed by the
            // empty-result ladder — see AiRetrievalQuery.nonRelaxableConstraints().
            AiCatalogSearchQuery query = AiCatalogSearchQuery.active(
                    queryEmbedding,
                    RAG_TOP_K,
                    h3Cells,
                    intent.maxPrice(),
                    intent.minRestaurantRating(),
                    Set.of(),
                    excludedAllergens);

            Map<UUID, Double> similarityByMenu = new LinkedHashMap<>();
            List<AiCatalogVectorHit> hits = aiCatalogVectorPort.search(query);
            for (AiCatalogVectorHit hit : hits) {
                if (!activeMenuItemsById.containsKey(hit.menuItemId())) {
                    continue;
                }
                similarityByMenu.merge(hit.menuItemId(), hit.similarity(), (a, b) -> a > b ? a : b);
            }
            return similarityByMenu;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    /**
     * H3 cells covering the delivery radius around the customer. Without a location the
     * delivery radius is not a constraint and no cell filter is sent.
     */
    private Set<String> deliveryRadiusCells(BigDecimal lat, BigDecimal lng, BigDecimal maxShippingDistanceKm) {
        if (lat == null || lng == null) {
            return Set.of();
        }
        Set<String> cells = geoPort.h3KRingRes9(lat.doubleValue(), lng.doubleValue(), maxShippingDistanceKm.doubleValue());
        return cells == null ? Set.of() : cells;
    }

    private Map<UUID, BigDecimal> computeDistanceByRestaurant(Map<UUID, Restaurant> activeRestaurants,
                                                              BigDecimal lat,
                                                              BigDecimal lng,
                                                              BigDecimal maxShippingDistanceKm) {
        if (lat == null || lng == null) {
            return Map.of();
        }

        Map<UUID, BigDecimal> distances = new LinkedHashMap<>();
        for (Restaurant restaurant : activeRestaurants.values()) {
            BigDecimal km = geoPort.haversineKm(
                    lat.doubleValue(),
                    lng.doubleValue(),
                    restaurant.getLatitude().doubleValue(),
                    restaurant.getLongitude().doubleValue()
            );
            if (km.compareTo(maxShippingDistanceKm) <= 0) {
                distances.put(restaurant.getId(), km);
            }
        }
        return distances;
    }

    private WeatherContext resolveWeatherContext(BigDecimal lat, BigDecimal lng) {
        if (lat == null || lng == null) {
            return WeatherContext.empty();
        }

        try {
            WeatherCacheService.WeatherResult result = weatherCacheService.getWeatherForLocation(
                    lat.doubleValue(), lng.doubleValue());
            return toWeatherContext(result.data(), result.h3Res8Cell());
        } catch (Exception ex) {
            return new WeatherContext(null, null, WeatherSignal.UNKNOWN, "not available");
        }
    }

    private WeatherContext toWeatherContext(WeatherData data, String h3) {
        if (data == null) {
            return new WeatherContext(null, h3, WeatherSignal.UNKNOWN, "not available");
        }
        String summary = extractWeatherSummary(data);
        WeatherSignal signal = resolveWeatherSignal(data);
        return new WeatherContext(data, h3, signal, summary);
    }

    private WeatherSignal resolveWeatherSignal(WeatherData data) {
        if (data == null) {
            return WeatherSignal.UNKNOWN;
        }
        if (data.isRaining()) {
            return WeatherSignal.RAINY;
        }
        Double tempC = data.temperatureCelsius();
        if (tempC != null && !Double.isNaN(tempC)) {
            if (tempC >= 31) {
                return WeatherSignal.HOT;
            }
            if (tempC <= 20) {
                return WeatherSignal.COLD;
            }
        }
        return WeatherSignal.NORMAL;
    }

    private String extractWeatherSummary(WeatherData data) {
        if (data == null) {
            return "not available";
        }
        String weatherMain = data.weatherMain() != null ? data.weatherMain() : "unknown";
        String weatherDesc = data.description() != null ? data.description() : "";
        String temp = data.temperatureCelsius() != null
                ? BigDecimal.valueOf(data.temperatureCelsius()).setScale(1, RoundingMode.HALF_UP) + "C"
                : "n/a";
        String summary = weatherMain + (weatherDesc.isBlank() ? "" : " (" + weatherDesc + ")") + ", temp=" + temp;
        if (data.windSpeedMs() != null) {
            summary += ", wind=" + BigDecimal.valueOf(data.windSpeedMs()).setScale(1, RoundingMode.HALF_UP) + "m/s";
        }
        if (data.precipitationMm() != null && data.precipitationMm() > 0) {
            summary += ", precip=" + BigDecimal.valueOf(data.precipitationMm()).setScale(1, RoundingMode.HALF_UP) + "mm";
        }
        return truncate(summary, 120);
    }

    private boolean hybridSearchEnabled() {
        return systemParameterPort.findById("ai.chat.hybrid_search.enabled")
                .map(SystemParameter::getValue)
                .map(Boolean::parseBoolean)
                .orElse(false);
    }

    private int rrfConstant() {
        return systemParameterPort.findById(FUSION_CONSTANT_KEY)
                .map(SystemParameter::getValue)
                .map(value -> {
                    try {
                        return Integer.parseInt(value.trim());
                    } catch (NumberFormatException ex) {
                        return ReciprocalRankFusion.DEFAULT_CONSTANT;
                    }
                })
                .orElse(ReciprocalRankFusion.DEFAULT_CONSTANT);
    }

    private List<UUID> retrieveLexicalIds(String prompt,
                                          RecommendationIntent intent,
                                          BigDecimal lat,
                                          BigDecimal lng,
                                          BigDecimal maxShippingDistanceKm,
                                          Map<UUID, MenuItem> activeMenuItemsById,
                                          Set<String> excludedAllergens) {
        if (!aiCatalogLexicalPort.isReady()) {
            return List.of();
        }
        try {
            Set<String> h3Cells = deliveryRadiusCells(lat, lng, maxShippingDistanceKm);
            AiCatalogSearchQuery query = AiCatalogSearchQuery.active(
                    List.of(),
                    RAG_TOP_K,
                    h3Cells,
                    intent.maxPrice(),
                    intent.minRestaurantRating(),
                    Set.of(),
                    excludedAllergens);
            return aiCatalogLexicalPort.search(VietnameseSynonyms.expand(normalizeForLexical(prompt)), query).stream()
                    .filter(hit -> activeMenuItemsById.containsKey(hit.menuItemId()))
                    .map(AiCatalogLexicalHit::menuItemId)
                    .toList();
        } catch (Exception ex) {
            return List.of();
        }
    }

    private BigDecimal maxShippingDistanceKm() {
        return systemParameterPort.findById("shipping.max_delivery_km")
                .map(SystemParameter::getValue)
                .map(BigDecimal::new)
                .orElse(BigDecimal.valueOf(DEFAULT_MAX_SHIPPING_KM));
    }

    private List<String> tokenize(String prompt) {
        String[] raw = TOKEN_SPLITTER.split(prompt.toLowerCase(Locale.ROOT));
        List<String> tokens = new ArrayList<>();
        for (String token : raw) {
            if (token.length() >= 2 && !tokens.contains(token)) {
                tokens.add(token);
            }
            if (tokens.size() >= 12) {
                break;
            }
        }
        return tokens;
    }

    private static boolean containsAny(String text, Set<String> hints) {
        for (String hint : hints) {
            if (text.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    private static boolean priceWithinIntent(BigDecimal price, RecommendationIntent intent) {
        if (price == null) {
            return false;
        }
        if (intent.minPrice() != null && price.compareTo(intent.minPrice()) < 0) {
            return false;
        }
        if (intent.maxPrice() != null && price.compareTo(intent.maxPrice()) > 0) {
            return false;
        }
        return true;
    }

    private static PriceRange extractPriceRange(String rawIntentText) {
        Matcher rangeMatcher = PRICE_RANGE_PATTERN.matcher(rawIntentText);
        if (rangeMatcher.find()) {
            BigDecimal min = parseMoney(rangeMatcher.group(1), rangeMatcher.group(2));
            BigDecimal max = parseMoney(rangeMatcher.group(3), rangeMatcher.group(4));
            if (min != null && max != null) {
                return min.compareTo(max) <= 0 ? new PriceRange(min, max) : new PriceRange(max, min);
            }
        }

        Matcher genericRangeMatcher = PRICE_RANGE_GENERIC_PATTERN.matcher(rawIntentText);
        if (genericRangeMatcher.find()) {
            BigDecimal min = parseMoney(genericRangeMatcher.group(1), genericRangeMatcher.group(2));
            BigDecimal max = parseMoney(genericRangeMatcher.group(3), genericRangeMatcher.group(4));
            if (min != null && max != null) {
                return min.compareTo(max) <= 0 ? new PriceRange(min, max) : new PriceRange(max, min);
            }
        }

        Matcher maxMatcher = PRICE_MAX_PATTERN.matcher(rawIntentText);
        if (maxMatcher.find()) {
            BigDecimal max = parseMoney(maxMatcher.group(1), maxMatcher.group(2));
            if (max != null) {
                return new PriceRange(null, max);
            }
        }

        Matcher minMatcher = PRICE_MIN_PATTERN.matcher(rawIntentText);
        if (minMatcher.find()) {
            BigDecimal min = parseMoney(minMatcher.group(1), minMatcher.group(2));
            if (min != null) {
                return new PriceRange(min, null);
            }
        }

        Matcher approxMatcher = PRICE_APPROX_PATTERN.matcher(rawIntentText);
        if (approxMatcher.find()) {
            BigDecimal value = parseMoney(approxMatcher.group(1), approxMatcher.group(2));
            if (value != null) {
                if (rawIntentText.contains("do lai") || rawIntentText.contains("tro xuong") || rawIntentText.contains("or less")) {
                    return new PriceRange(null, value);
                }
                BigDecimal delta = value.multiply(BigDecimal.valueOf(0.2));
                return new PriceRange(value.subtract(delta), value.add(delta));
            }
        }

        return null;
    }

    private static BigDecimal extractMinRating(String rawIntentText) {
        Matcher ratingMatcher = RATING_MIN_PATTERN.matcher(rawIntentText);
        if (ratingMatcher.find()) {
            BigDecimal value = parseRating(ratingMatcher.group(1));
            return clampRating(value);
        }

        Matcher suffixMatcher = RATING_MIN_SUFFIX_PATTERN.matcher(rawIntentText);
        if (suffixMatcher.find()) {
            BigDecimal value = parseRating(suffixMatcher.group(1));
            return clampRating(value);
        }

        return null;
    }

    private static BigDecimal parseRating(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.replace(',', '.');
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static BigDecimal clampRating(BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        if (value.compareTo(BigDecimal.valueOf(5)) > 0) {
            return BigDecimal.valueOf(5);
        }
        return value;
    }

    private static Integer extractPeopleCount(String rawIntentText) {
        Matcher peopleMatcher = PEOPLE_COUNT_PATTERN.matcher(rawIntentText);
        if (!peopleMatcher.find()) {
            return null;
        }
        try {
            return Integer.parseInt(peopleMatcher.group(1));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static BigDecimal parseMoney(String amountRaw, String unitRaw) {
        if (amountRaw == null || amountRaw.isBlank()) {
            return null;
        }

        String digits = amountRaw.replaceAll("[^0-9]", "");
        if (digits.isBlank()) {
            return null;
        }

        BigDecimal base = new BigDecimal(digits);
        String unit = unitRaw == null ? "" : unitRaw.toLowerCase(Locale.ROOT);

        if (unit.contains("tr") || unit.equals("m")) {
            return base.multiply(BigDecimal.valueOf(1_000_000));
        }
        if (unit.contains("k") || unit.contains("nghin")) {
            return base.multiply(BigDecimal.valueOf(1_000));
        }
        if (base.compareTo(BigDecimal.valueOf(1_000)) < 0) {
            return base.multiply(BigDecimal.valueOf(1_000));
        }
        return base;
    }

    private static boolean containsAny(Set<String> tokens, Set<String> hints) {
        for (String token : tokens) {
            if (hints.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean restaurantMatchesRating(Restaurant restaurant, RecommendationIntent intent) {
        if (intent.minRestaurantRating() == null) {
            return true;
        }
        if (restaurant == null || restaurant.getAvgRating() == null) {
            return false;
        }
        return restaurant.getAvgRating().compareTo(intent.minRestaurantRating()) >= 0;
    }

    private static boolean isLikelySpicy(MenuItem item) {
        String blob = normalizeForSearch(item.getName() + " " + safe(item.getDescription()));
        return containsAny(blob, SPICY_HINTS);
    }

    private static boolean isLikelyVegetarian(MenuItem item) {
        String blob = normalizeForSearch(item.getName() + " " + safe(item.getDescription()));
        if (containsAny(blob, VEGETARIAN_HINTS)) {
            return true;
        }
        return !containsAny(blob, NON_VEGETARIAN_HINTS);
    }

    private static boolean isLikelyWarm(MenuItem item) {
        String blob = normalizeForSearch(item.getName() + " " + safe(item.getDescription()));
        return containsAny(blob, WARM_HINTS);
    }

    private static boolean isLikelyCold(MenuItem item) {
        String blob = normalizeForSearch(item.getName() + " " + safe(item.getDescription()));
        return containsAny(blob, COLD_HINTS);
    }

    private static Set<String> extractExcludedProteins(String normalizedText) {
        Set<String> excluded = new HashSet<>();
        if (normalizedText == null || normalizedText.isBlank()) {
            return excluded;
        }
        for (Map.Entry<String, String> entry : NEGATED_PROTEIN_HINTS.entrySet()) {
            Pattern pattern = Pattern.compile("\\b" + Pattern.quote(entry.getKey()) + "\\b");
            if (pattern.matcher(normalizedText).find()) {
                excluded.add(entry.getValue());
            }
        }
        return excluded;
    }

    private static Set<String> proteinTokensFor(Set<String> categories) {
        Set<String> tokens = new HashSet<>();
        for (String category : categories) {
            tokens.add(category);
            tokens.addAll(PROTEIN_TOKENS_BY_CATEGORY.getOrDefault(category, Set.of()));
        }
        return tokens;
    }

    private static boolean hasAnyToken(MenuItem item, Set<String> requiredTokens) {
        // Whole-word matching: "bo" (beef) must not match "bowl", and "ga" must not match
        // "garlic". Substring matching admitted unrelated dishes and blocked the exact one.
        String blob = " " + normalizeForLexical(item.getName() + " " + safe(item.getDescription())) + " ";
        for (String token : requiredTokens) {
            String normalized = normalizeForLexical(token);
            if (!normalized.isEmpty() && blob.contains(" " + normalized + " ")) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesMealType(RecommendationIntent intent, MenuItem item) {
        if (intent.mealTypePreference() == MealTypePreference.ANY) {
            return false;
        }
        String blob = normalizeForSearch(item.getName() + " " + safe(item.getDescription()));
        return switch (intent.mealTypePreference()) {
            case SNACK -> containsAny(blob, SNACK_HINTS);
            case MAIN -> containsAny(blob, MAIN_MEAL_HINTS);
            case FAST_FOOD -> containsAny(blob, FAST_FOOD_HINTS);
            default -> false;
        };
    }

    private static String normalizeForSearch(String text) {
        if (text == null) {
            return "";
        }
        String lowered = normalizeTeencode(text.toLowerCase(Locale.ROOT));
        String normalized = Normalizer.normalize(lowered, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return normalized.replaceAll("[^\\p{L}\\p{Nd}]+", "");
    }

    /**
     * Space-preserving counterpart of {@link #normalizeForSearch}. The lexical path compares
     * word sequences with trigram similarity, so deleting separators turns a sentence into one
     * opaque token: multi-word synonyms stop matching and shared-trigram scores collapse below
     * the word-similarity threshold. {@code đ} is folded explicitly because NFD does not
     * decompose it and the indexed column stores {@code d}.
     */
    private static String normalizeForLexical(String text) {
        if (text == null) {
            return "";
        }
        String lowered = normalizeTeencode(text.toLowerCase(Locale.ROOT)).replace('đ', 'd');
        String normalized = Normalizer.normalize(lowered, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return normalized.replaceAll("[^\\p{L}\\p{Nd}]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /**
     * Real customers type shorthand and teencode. Normalising it before intent extraction keeps
     * the money, quantity and negation patterns working on the text people actually send.
     * Whole-word replacement only, so a budget suffix like "80k" is never rewritten.
     */
    private static String normalizeTeencode(String lowered) {
        String normalized = lowered;
        for (Map.Entry<String, String> entry : TEENCODE.entrySet()) {
            normalized = normalized.replaceAll(
                    "\\b" + java.util.regex.Pattern.quote(entry.getKey()) + "\\b",
                    java.util.regex.Matcher.quoteReplacement(entry.getValue()));
        }
        return normalized;
    }

    private static String normalizeForIntent(String text) {
        if (text == null) {
            return "";
        }
        String lowered = text.toLowerCase(Locale.ROOT);
        String normalized = Normalizer.normalize(lowered, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return normalized.replaceAll("[^\\p{L}\\p{Nd}\\s\\.,-]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String raw, int maxLen) {
        if (raw == null) {
            return null;
        }
        if (raw.length() <= maxLen) {
            return raw;
        }
        return raw.substring(0, maxLen);
    }

    private record PriceRange(BigDecimal minPrice, BigDecimal maxPrice) {
    }

    private record ScoredMenuItem(MenuItem item, int score) {
    }

    private record WeatherContext(WeatherData data,
                                  String weatherH3IndexRes8,
                                  WeatherSignal signal,
                                  String summary) {

        private static WeatherContext empty() {
            return new WeatherContext(null, null, WeatherSignal.UNKNOWN, "not available");
        }
    }

    private enum WeatherSignal {
        HOT,
        COLD,
        RAINY,
        NORMAL,
        UNKNOWN
    }
}
