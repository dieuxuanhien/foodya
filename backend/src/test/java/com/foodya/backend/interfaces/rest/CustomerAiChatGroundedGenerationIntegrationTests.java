package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.dto.AiDraftRequest;
import com.foodya.backend.application.dto.AiDraftResult;
import com.foodya.backend.application.dto.AiRecommendationDraft;
import com.foodya.backend.application.ports.out.AiDraftPort;
import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.TokenPort;
import com.foodya.backend.domain.entities.MenuCategory;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.entities.UserAccount;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import com.foodya.backend.domain.value_objects.UserRole;
import com.foodya.backend.domain.value_objects.UserStatus;
import com.foodya.backend.infrastructure.mapper.MenuCategoryMapper;
import com.foodya.backend.infrastructure.mapper.MenuItemMapper;
import com.foodya.backend.infrastructure.mapper.RestaurantMapper;
import com.foodya.backend.infrastructure.persistence.models.AiChatHistoryPersistenceModel;
import com.foodya.backend.infrastructure.repository.AiChatHistoryRepository;
import com.foodya.backend.infrastructure.repository.CartItemRepository;
import com.foodya.backend.infrastructure.repository.CartRepository;
import com.foodya.backend.infrastructure.repository.MenuCategoryRepository;
import com.foodya.backend.infrastructure.repository.MenuItemRepository;
import com.foodya.backend.infrastructure.repository.OrderManagementRepository;
import com.foodya.backend.infrastructure.repository.OrderRepository;
import com.foodya.backend.infrastructure.repository.RestaurantRepository;
import com.foodya.backend.infrastructure.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end grounding behaviour through the customer chat endpoint: the model is stubbed so the
 * validator can be exercised deterministically. A fabricated identifier must never reach the
 * response, catalogue facts must come from the database, and every answer persists a trace.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerAiChatGroundedGenerationIntegrationTests {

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

    @MockitoBean
    private AiDraftPort aiDraftPort;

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
    void fabricatedIdentifierIsDroppedAndOnlyValidatedItemsAreReturned() throws Exception {
        UserAccount customer = seedUser("grounding-customer", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("grounding-merchant", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant);
        MenuCategory category = seedCategory(restaurant);
        MenuItem phoBo = seedMenuItem(restaurant, category, "Phở Bò", "65000");
        seedMenuItem(restaurant, category, "Phở Gà", "62000");

        UUID fabricated = UUID.randomUUID();
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(
                                new AiRecommendationDraft(fabricated.toString(), "invented dish"),
                                new AiRecommendationDraft(phoBo.getId().toString(), "warm bowl")),
                        "Thử phở bò nhé", 120, 18));

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"pho for lunch","lat":10.77,"lng":106.70}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.responseSummary").value("Thử phở bò nhé"))
                .andExpect(jsonPath("$.data.recommendations.length()").value(1))
                .andExpect(jsonPath("$.data.recommendations[0].menuItemId")
                        .value(phoBo.getId().toString()))
                .andExpect(jsonPath("$.data.recommendations[0].menuItemName").value("Phở Bò"))
                .andExpect(jsonPath("$.data.recommendations[0].price").value(65000))
                .andExpect(jsonPath("$.data.recommendations[0].reason").value("warm bowl"))
                .andExpect(jsonPath("$.data.recommendations[*].menuItemId")
                        .value(not(hasItem(fabricated.toString()))));

        String trace = onlyTrace();
        assertThat(trace)
                .contains("\"fallback_fired\":false")
                .contains("\"chosen_ids\":[\"" + phoBo.getId() + "\"]")
                .contains("\"prompt_tokens\":120")
                .contains("\"completion_tokens\":18");
        assertThat(trace).doesNotContain(fabricated.toString());
    }

    @Test
    void fabricatedOnlyOutputFallsBackToTheDeterministicListWithTheFallbackMessage() throws Exception {
        UserAccount customer = seedUser("fallback-customer", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("fallback-merchant", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant);
        MenuCategory category = seedCategory(restaurant);
        seedMenuItem(restaurant, category, "Phở Bò", "65000");
        seedMenuItem(restaurant, category, "Phở Gà", "62000");

        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(UUID.randomUUID().toString(), "invented")),
                        "Made up answer", 40, 6));

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"pho for lunch"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.responseSummary")
                        .value("Recommendation unavailable, fallback list returned."))
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                        .value(hasItem("Phở Bò")))
                .andExpect(jsonPath("$.data.recommendations[*].menuItemName")
                        .value(hasItem("Phở Gà")));

        assertThat(onlyTrace()).contains("\"fallback_fired\":true");
    }

    @Test
    void candidateRowsSentToTheModelCarryExplicitCatalogIdentifiers() throws Exception {
        UserAccount customer = seedUser("candidate-customer", UserRole.CUSTOMER);
        UserAccount merchant = seedUser("candidate-merchant", UserRole.MERCHANT);
        Restaurant restaurant = seedRestaurant(merchant);
        MenuCategory category = seedCategory(restaurant);
        MenuItem phoBo = seedMenuItem(restaurant, category, "Phở Bò", "65000");

        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.getId().toString(), "warm bowl")),
                        "ok", 1, 1));

        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/ai/chats")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"pho for lunch"}
                                """))
                .andExpect(status().isOk());

        ArgumentCaptor<AiDraftRequest> captor = ArgumentCaptor.forClass(AiDraftRequest.class);
        verify(aiDraftPort).generateRecommendationDraft(captor.capture());
        assertThat(captor.getValue().systemInstruction()).isNotBlank();
        assertThat(captor.getValue().candidates())
                .extracting(candidate -> candidate.menuItemId())
                .contains(phoBo.getId());
    }

    private String onlyTrace() {
        List<AiChatHistoryPersistenceModel> histories = aiChatHistoryRepository.findAll();
        assertThat(histories).hasSize(1);
        return histories.get(0).getRetrievalTraceJson();
    }

    private UserAccount seedUser(String stem, UserRole role) {
        com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel user =
                new com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel();
        user.setUsername(stem);
        user.setEmail(stem + "@test.local");
        user.setPhoneNumber("+8490" + Math.abs(stem.hashCode() % 10000000));
        user.setFullName(stem);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash("$2a$10$abcdefghijklmnopqrstuv");
        return new com.foodya.backend.infrastructure.mapper.UserAccountMapper()
                .toDomain(userAccountRepository.save(user));
    }

    private Restaurant seedRestaurant(UserAccount owner) {
        Restaurant restaurant = new Restaurant();
        restaurant.setOwnerUserId(owner.getId());
        restaurant.setName("Quán Phở Sài Gòn");
        restaurant.setCuisineType("Vietnamese");
        restaurant.setDescription("desc");
        restaurant.setAddressLine("123 Test Street");
        restaurant.setLatitude(new BigDecimal("10.7700000"));
        restaurant.setLongitude(new BigDecimal("106.7000000"));
        restaurant.setH3IndexRes9(geoService.h3Res9(10.77, 106.7));
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant.setOpen(true);
        restaurant.setMaxDeliveryKm(new BigDecimal("8.0"));
        var saved = restaurantRepository.save(restaurantMapper.toPersistence(restaurant));
        return restaurantMapper.toDomain(saved);
    }

    private MenuCategory seedCategory(Restaurant restaurant) {
        MenuCategory category = new MenuCategory();
        category.setRestaurantId(restaurant.getId());
        category.setName("Main");
        category.setSortOrder(1);
        category.setActive(true);
        var saved = menuCategoryRepository.save(menuCategoryMapper.toPersistence(category));
        return menuCategoryMapper.toDomain(saved);
    }

    private MenuItem seedMenuItem(Restaurant restaurant, MenuCategory category, String name, String price) {
        MenuItem item = new MenuItem();
        item.setRestaurantId(restaurant.getId());
        item.setCategoryId(category.getId());
        item.setName(name);
        item.setDescription(name + " description");
        item.setImageUrl("https://cdn.foodya.test/" + name + ".jpg");
        item.setPrice(new BigDecimal(price));
        item.setActive(true);
        item.setAvailable(true);
        var saved = menuItemRepository.save(menuItemMapper.toPersistence(item));
        return menuItemMapper.toDomain(saved);
    }
}
