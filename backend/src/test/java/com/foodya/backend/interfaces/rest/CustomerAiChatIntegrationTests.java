package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.TokenPort;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import com.foodya.backend.domain.value_objects.UserRole;
import com.foodya.backend.infrastructure.mapper.AuthPersistenceMapper;
import com.foodya.backend.domain.value_objects.UserStatus;
import com.foodya.backend.domain.entities.MenuCategory;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.entities.UserAccount;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import com.foodya.backend.infrastructure.repository.AiChatHistoryRepository;
import com.foodya.backend.infrastructure.repository.CartItemRepository;
import com.foodya.backend.infrastructure.repository.CartRepository;
import com.foodya.backend.infrastructure.repository.MenuCategoryRepository;
import com.foodya.backend.infrastructure.repository.MenuItemRepository;
import com.foodya.backend.infrastructure.repository.OrderManagementRepository;
import com.foodya.backend.infrastructure.repository.OrderRepository;
import com.foodya.backend.infrastructure.repository.RestaurantRepository;
import com.foodya.backend.infrastructure.repository.UserAccountRepository;
import com.foodya.backend.infrastructure.mapper.MenuCategoryMapper;
import com.foodya.backend.infrastructure.mapper.MenuItemMapper;
import com.foodya.backend.infrastructure.mapper.RestaurantMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.foodya.backend.application.ports.out.AiDraftPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.Objects;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerAiChatIntegrationTests {

    @MockitoBean
    private AiDraftPort aiDraftPort;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    @Autowired
    private MenuCategoryRepository menuCategoryRepository;

    @Autowired
    private MenuItemRepository menuItemRepository;

    @Autowired
    private AiChatHistoryRepository aiChatHistoryRepository;

    @Autowired
    private OrderManagementRepository orderManagementRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private TokenPort tokenService;

    @Autowired
    private GeoPort geoService;

    @Autowired
    private RestaurantMapper restaurantMapper;

    @Autowired
    private MenuCategoryMapper menuCategoryMapper;

    @Autowired
    private MenuItemMapper menuItemMapper;

    @BeforeEach
    void setUp() {
        aiChatHistoryRepository.deleteAll();
        orderManagementRepository.deleteAll();
        orderRepository.deleteAll();
        cartItemRepository.deleteAll();
        cartRepository.deleteAll();
        menuItemRepository.deleteAll();
        menuCategoryRepository.deleteAll();
        restaurantRepository.deleteAll();
        userAccountRepository.deleteAll();
    }

    @Test
    void recommendationQueryKeepsOnlyEligiblePricesAndTheAvailableComparisonItem() {
        Restaurant shop = seedRestaurant(seedUser("ai-scope", UserRole.MERCHANT), "Local");
        MenuCategory category = seedCategory(shop, "Main", 1);
        MenuItem anchor = seedMenuItem(shop, category, "Anchor", new BigDecimal("85000"), true);
        MenuItem cheap = seedMenuItem(shop, category, "Affordable", new BigDecimal("55000"), true);
        seedMenuItem(shop, category, "Expensive", new BigDecimal("95000"), true);
        seedMenuItem(shop, category, "Hidden", new BigDecimal("51000"), false);
        Restaurant other = seedRestaurant(seedUser("ai-other", UserRole.MERCHANT), "Other");
        seedMenuItem(other, seedCategory(other, "Other", 1), "Elsewhere", new BigDecimal("52000"), true);

        var shops = java.util.List.of(shop.getId());
        org.assertj.core.api.Assertions.assertThat(menuItemRepository.findRecommendationItems(
                shops, null, new BigDecimal("55000"), anchor.getId()))
                .extracting("id").containsExactlyInAnyOrder(cheap.getId(), anchor.getId());
        org.assertj.core.api.Assertions.assertThat(menuItemRepository.findRecommendationItems(
                shops, new BigDecimal("85000"), new BigDecimal("90000"), null))
                .extracting("id").containsExactly(anchor.getId());
    }

    @Test
    void createChatReturnsInternalAvailableRecommendations() throws Exception {
        UserAccount customer = seedUser("ai-customer-1", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("ai-merchant-1", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant, "Pho Chef");
        MenuCategory category = seedCategory(restaurant, "Main", 1);
        seedMenuItem(restaurant, category, "Pho Bo", new BigDecimal("65000"), true);
        seedMenuItem(restaurant, category, "Pho Ga", new BigDecimal("62000"), true);
        seedMenuItem(restaurant, category, "Hidden Pho", new BigDecimal("50000"), false);

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                        .content("""
                                {
                                  "prompt":"pho for lunch",
                                  "lat":10.77,
                                  "lng":106.70
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.prompt").value("pho for lunch"))
                .andExpect(jsonPath("$.data.recommendations[0].menuItemName").exists())
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                    .value(Objects.requireNonNull(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Hidden Pho")))));
    }

    @Test
    void impossibleRequestsReturnNoMatchesWithoutSpendingGenerationQuota() throws Exception {
        UserAccount customer = seedUser("ai-customer-strict", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("ai-merchant-strict", UserRole.MERCHANT);
        Restaurant shop = seedRestaurant(merchant, "Local");
        MenuCategory category = seedCategory(shop, "Main", 1);
        seedMenuItem(shop, category, "Phở Bò Tái", new BigDecimal("65000"), true);
        seedMenuItem(shop, category, "Pizza Margherita", new BigDecimal("75000"), true);
        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());
        for (String request : java.util.List.of(
                """
                {"prompt":"Chỉ tìm phở dưới 10.000 đồng. Nếu không có thì nói không có."}
                """,
                """
                {"prompt":"Cả nhóm 4 người, tổng ngân sách 200k, mỗi người một phần. Gợi ý món Việt không cay."}
                """,
                """
                {"prompt":"Tôi cần quán phở giao được tới chỗ tôi ở Hà Nội.","lat":21.0285,"lng":105.8542}
                """,
                """
                {"prompt":"Mình muốn gọi bánh pizza kỳ lân phủ vàng sao Hỏa, chỉ tìm đúng món này."}
                """)) {
            mockMvc.perform(post("/api/v1/customer/ai/chats")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content(request))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.responseSummary").isNotEmpty())
                    .andExpect(jsonPath("$.data.recommendations").isEmpty());
        }
        org.mockito.Mockito.verifyNoInteractions(aiDraftPort);
    }

    @Test
    void cheaperFollowUpUsesTheFirstReturnedMenuIdAndInheritsDishFamily() throws Exception {
        UserAccount customer = seedUser("ai-customer-follow", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("ai-merchant-follow", UserRole.MERCHANT);
        Restaurant shop = seedRestaurant(merchant, "Nearby");
        MenuCategory category = seedCategory(shop, "Main", 1);
        seedMenuItem(shop, category, "Phở Bò Tái", new BigDecimal("85000"), true);
        seedMenuItem(shop, category, "Phở Gà", new BigDecimal("70000"), true);
        seedMenuItem(shop, category, "Burger", new BigDecimal("35000"), true);
        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());
        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"Phở bò tái gần đây dưới 100k","lat":10.77,"lng":106.70}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recommendations[0].menuItemName").value("Phở Bò Tái"));

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"Có gì rẻ hơn gần đây?","lat":10.77,"lng":106.70}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recommendations.length()").value(1))
                .andExpect(jsonPath("$.data.recommendations[0].menuItemName").value("Phở Gà"));
        org.mockito.Mockito.verifyNoInteractions(aiDraftPort);
    }

    @Test
    void historyReturnsNewestFirst() throws Exception {
        UserAccount customer = seedUser("ai-customer-2", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("ai-merchant-2", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant, "Com Kitchen");
        MenuCategory category = seedCategory(restaurant, "Main", 1);
        seedMenuItem(restaurant, category, "Com Tam", new BigDecimal("45000"), true);

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                        .content("{" +
                                "\"prompt\":\"first request\"" +
                                "}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                        .content("{" +
                                "\"prompt\":\"second request\"" +
                                "}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].prompt").value("second request"))
                .andExpect(jsonPath("$.data[1].prompt").value("first request"));
    }

            @Test
            void createChatForNearbyRestaurantsRespectsShippingDistance() throws Exception {
            UserAccount customer = seedUser("ai-customer-nearby", UserRole.CUSTOMER);
            UserAccount merchant = seedUser("ai-merchant-nearby", UserRole.MERCHANT);

            Restaurant near = seedRestaurant(merchant, "Near Pho");
            MenuCategory nearCategory = seedCategory(near, "Main", 1);
            seedMenuItem(near, nearCategory, "Pho Gan Day", new BigDecimal("65000"), true);

            Restaurant far = seedRestaurant(merchant, "Far Noodles");
            far.setLatitude(new BigDecimal("11.0200000"));
            far.setLongitude(new BigDecimal("107.0200000"));
            var farEntity = restaurantMapper.toPersistence(far);
            @SuppressWarnings("null")
            var savedFar = restaurantRepository.save(farEntity);
            far = restaurantMapper.toDomain(savedFar);
            MenuCategory farCategory = seedCategory(far, "Main", 1);
            seedMenuItem(far, farCategory, "Pho Xa", new BigDecimal("70000"), true);

            String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

            mockMvc.perform(post("/api/v1/customer/ai/chats")
                    .header("Authorization", "Bearer " + token)
                    .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                    .content("""
                        {
                          "prompt":"Nha hang nao gan day",
                          "lat":10.77,
                          "lng":106.70
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.responseSummary")
                    .value(Objects.requireNonNull(org.hamcrest.Matchers.containsString("gần bạn"))))
                .andExpect(jsonPath("$.data.recommendations[*].restaurantName")
                    .value(Objects.requireNonNull(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Far Noodles")))));
            }

            @Test
            void createChatWithNonSpicyIntentExcludesSpicyItems() throws Exception {
            UserAccount customer = seedUser("ai-customer-non-spicy", UserRole.CUSTOMER);
            UserAccount merchant = seedUser("ai-merchant-non-spicy", UserRole.MERCHANT);
            Restaurant restaurant = seedRestaurant(merchant, "Hue Kitchen");
            MenuCategory category = seedCategory(restaurant, "Main", 1);

            seedMenuItem(restaurant, category, "Bun Bo Hue cay", new BigDecimal("70000"), true);
            seedMenuItem(restaurant, category, "Pho Ga Thanh Dam", new BigDecimal("65000"), true);

            String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

            mockMvc.perform(post("/api/v1/customer/ai/chats")
                    .header("Authorization", "Bearer " + token)
                    .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                    .content("""
                        {
                          "prompt":"toi muon mon khong cay"
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                    .value(Objects.requireNonNull(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Bun Bo Hue cay")))));
            }

                        @Test
                        void createChatWithPriceBudgetFiltersExpensiveItems() throws Exception {
                        UserAccount customer = seedUser("ai-customer-budget", UserRole.CUSTOMER);
                        UserAccount merchant = seedUser("ai-merchant-budget", UserRole.MERCHANT);
                        Restaurant restaurant = seedRestaurant(merchant, "Budget Kitchen");
                        MenuCategory category = seedCategory(restaurant, "Main", 1);

                        seedMenuItem(restaurant, category, "Com Ga 45k", new BigDecimal("45000"), true);
                        seedMenuItem(restaurant, category, "Steak Premium 150k", new BigDecimal("150000"), true);

                        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

                        mockMvc.perform(post("/api/v1/customer/ai/chats")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                                        .content("""
                                                {
                                                    "prompt":"toi muon mon tam 50k do lai"
                                                }
                                                """))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                                        .value(Objects.requireNonNull(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Steak Premium 150k")))));
                        }

                        @Test
                        void createChatWithRangeBudgetForTwoPeopleAndMinRating() throws Exception {
                        UserAccount customer = seedUser("ai-customer-range-budget", UserRole.CUSTOMER);
                        UserAccount merchant = seedUser("ai-merchant-range-budget", UserRole.MERCHANT);

                        Restaurant highRated = seedRestaurant(merchant, "High Rated Bistro");
                        highRated.setAvgRating(new BigDecimal("4.7"));
                        var highRatedEntity = restaurantMapper.toPersistence(highRated);
                        @SuppressWarnings("null")
                        var savedHighRated = restaurantRepository.save(highRatedEntity);
                        highRated = restaurantMapper.toDomain(savedHighRated);

                        MenuCategory highRatedCategory = seedCategory(highRated, "Main", 1);
                        seedMenuItem(highRated, highRatedCategory, "Com Suon 50k", new BigDecimal("50000"), true);
                        seedMenuItem(highRated, highRatedCategory, "Steak 95k", new BigDecimal("95000"), true);

                        Restaurant lowRated = seedRestaurant(merchant, "Low Rated Eatery");
                        lowRated.setAvgRating(new BigDecimal("3.8"));
                        var lowRatedEntity = restaurantMapper.toPersistence(lowRated);
                        @SuppressWarnings("null")
                        var savedLowRated = restaurantRepository.save(lowRatedEntity);
                        lowRated = restaurantMapper.toDomain(savedLowRated);

                        MenuCategory lowRatedCategory = seedCategory(lowRated, "Main", 1);
                        seedMenuItem(lowRated, lowRatedCategory, "Com Binh Dan 45k", new BigDecimal("45000"), true);

                        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

                        mockMvc.perform(post("/api/v1/customer/ai/chats")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                                        .content("""
                                                {
                                                    "prompt":"toi can mon khoang 80-120k cho 2 nguoi, rating tu 4.5 tro len"
                                                }
                                                """))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                                        .value(Objects.requireNonNull(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Steak 95k")))))
                                .andExpect(jsonPath("$.data.recommendations[*].restaurantName")
                                        .value(Objects.requireNonNull(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Low Rated Eatery")))));
                        }

    private static final String DISCLAIMER_VI =
            "Thông tin dị ứng chỉ mang tính tham khảo — vui lòng xác nhận với nhà hàng.";

    @Test
    void peanutAllergyQueryNeverReturnsItemsListingPeanutsOrUnknown() throws Exception {
        UserAccount customer = seedUser("ai-customer-peanut", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("ai-merchant-peanut", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant, "Peanut Safe Kitchen");
        MenuCategory category = seedCategory(restaurant, "Main", 1);

        seedMenuItem(restaurant, category, "Pho Bo", new BigDecimal("65000"), true,
                metadataWithAllergens("gluten"));
        seedMenuItem(restaurant, category, "Goi Du Du", new BigDecimal("45000"), true,
                metadataWithAllergens("peanut"));
        seedMenuItem(restaurant, category, "Banh Dau Phong", new BigDecimal("40000"), true,
                metadataWithAllergens("peanut", "gluten"));
        seedMenuItem(restaurant, category, "House Special", new BigDecimal("50000"), true,
                metadataWithAllergens("unknown"));
        seedMenuItem(restaurant, category, "Mystery Dish", new BigDecimal("30000"), true,
                metadataWithAllergens());
        seedMenuItem(restaurant, category, "Steamed Rice", new BigDecimal("20000"), true,
                metadataWithAllergens("gluten"));

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                        .content("""
                                {
                                  "prompt":"toi di ung dau phong, goi y mon nao",
                                  "lat":10.77,
                                  "lng":106.70
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                        .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.anyOf(
                                org.hamcrest.Matchers.hasItem("Goi Du Du"),
                                org.hamcrest.Matchers.hasItem("Banh Dau Phong"),
                                org.hamcrest.Matchers.hasItem("House Special"),
                                org.hamcrest.Matchers.hasItem("Mystery Dish")))))
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                        .value(org.hamcrest.Matchers.hasItem("Steamed Rice")))
                .andExpect(jsonPath("$.data.responseSummary")
                        .value(org.hamcrest.Matchers.containsString(DISCLAIMER_VI)));
    }

    @Test
    void aStatedAllergyPersistsForSubsequentTurnsOfTheChatSession() throws Exception {
        UserAccount customer = seedUser("ai-customer-peanut-2", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("ai-merchant-peanut-2", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant, "Peanut Session Kitchen");
        MenuCategory category = seedCategory(restaurant, "Main", 1);

        seedMenuItem(restaurant, category, "Goi Du Du", new BigDecimal("45000"), true,
                metadataWithAllergens("peanut"));
        seedMenuItem(restaurant, category, "Pho Ga", new BigDecimal("62000"), true,
                metadataWithAllergens("gluten"));

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        // First turn states the allergy.
        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                        .content("{\"prompt\":\"toi di ung dau phong\"}"))
                .andExpect(status().isOk());

        // Follow-up turn must not reintroduce the peanut item.
        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(Objects.requireNonNull(MediaType.APPLICATION_JSON))
                        .content("{\"prompt\":\"con mon nao khong\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                        .value(org.hamcrest.Matchers.everyItem(
                                org.hamcrest.Matchers.not(org.hamcrest.Matchers.equalTo("Goi Du Du")))))
                .andExpect(jsonPath("$.data.responseSummary")
                        .value(org.hamcrest.Matchers.containsString(DISCLAIMER_VI)));
    }

    private MenuItemMetadata metadataWithAllergens(String... allergens) {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(java.util.List.of(allergens));
        return metadata;
    }

    private MenuItem seedMenuItem(Restaurant restaurant,
                                  MenuCategory category,
                                  String name,
                                  BigDecimal price,
                                  boolean available) {
        return seedMenuItem(restaurant, category, name, price, available, null);
    }

    private MenuItem seedMenuItem(Restaurant restaurant,
                                  MenuCategory category,
                                  String name,
                                  BigDecimal price,
                                  boolean available,
                                  MenuItemMetadata metadata) {
        MenuItem item = new MenuItem();
        item.setRestaurantId(restaurant.getId());
        item.setCategoryId(category.getId());
        item.setName(name);
        item.setDescription(name + " description");
        item.setPrice(price);
        item.setActive(true);
        item.setAvailable(available);
        item.setMetadata(metadata);
        var persistenceModel = menuItemMapper.toPersistence(item);
        @SuppressWarnings("null")
        var saved = menuItemRepository.save(persistenceModel);
        return menuItemMapper.toDomain(saved);
    }

    private UserAccount seedUser(String stem, UserRole role) {
        com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel user = new com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel();
        user.setUsername(stem);
        user.setEmail(stem + "@test.local");
        user.setPhoneNumber("+8490" + Math.abs(stem.hashCode() % 10000000));
        user.setFullName(stem);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash("$2a$10$abcdefghijklmnopqrstuv");
        return new com.foodya.backend.infrastructure.mapper.UserAccountMapper().toDomain(userAccountRepository.save(user));
    }

    private Restaurant seedRestaurant(UserAccount owner, String name) {
        Restaurant restaurant = new Restaurant();
        restaurant.setOwnerUserId(owner.getId());
        restaurant.setName(name);
        restaurant.setCuisineType("Vietnamese");
        restaurant.setDescription(name + " desc");
        restaurant.setAddressLine("123 Test Street");
        restaurant.setLatitude(new BigDecimal("10.7700000"));
        restaurant.setLongitude(new BigDecimal("106.7000000"));
        restaurant.setH3IndexRes9(geoService.h3Res9(10.77, 106.7));
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant.setOpen(true);
        restaurant.setMaxDeliveryKm(new BigDecimal("8.0"));
        var persistenceModel = restaurantMapper.toPersistence(restaurant);
        @SuppressWarnings("null")
        var saved = restaurantRepository.save(persistenceModel);
        return restaurantMapper.toDomain(saved);
    }

    private MenuCategory seedCategory(Restaurant restaurant, String name, int sortOrder) {
        MenuCategory category = new MenuCategory();
        category.setRestaurantId(restaurant.getId());
        category.setName(name);
        category.setSortOrder(sortOrder);
        category.setActive(true);
        var persistenceModel = menuCategoryMapper.toPersistence(category);
        @SuppressWarnings("null")
        var saved = menuCategoryRepository.save(persistenceModel);
        return menuCategoryMapper.toDomain(saved);
    }
}
