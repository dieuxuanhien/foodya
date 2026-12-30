package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.dto.UserAccountData;
import com.foodya.backend.application.ports.out.TokenPort;
import com.foodya.backend.domain.value_objects.UserRole;
import com.foodya.backend.domain.value_objects.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel;
import com.foodya.backend.infrastructure.repository.UserAccountRepository;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:foodya_openapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "foodya.sepay.sandbox-enabled=true", "foodya.sepay.account=1234567890", "foodya.sepay.webhook-secret=fixture"
})
@ActiveProfiles("test")
class OpenApiLiveRouteSmokeIntegrationTests {

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    private com.foodya.backend.application.ports.out.GeoPort geo;

    private static final String PASSWORD = "Strong@123";
    private static final String SEEDED_ADMIN_USER_ID = "12121212-1212-1212-1212-121212121212";
    private static final String SEEDED_MERCHANT_USER_ID = "13131313-1313-1313-1313-131313131313";
    private static final String SEEDED_DELIVERY_USER_ID = "14141414-1414-1414-1414-141414141414";
    private static final String SEEDED_CUSTOMER_USER_ID = "15151515-1515-1515-1515-151515151515";
    private static final String SEEDED_RESTAURANT_ID = "16161616-1616-1616-1616-161616161616";
    private static final String SEEDED_CATEGORY_ID = "17171717-1717-1717-1717-171717171717";
    private static final String SEEDED_MENU_ITEM_ID = "18181818-1818-1818-1818-181818181818";
    private static final String SEEDED_ACCEPTED_ORDER_ID = "3c3c3c3c-3c3c-3c3c-3c3c-3c3c3c3c3c3c";
    private static final String SEEDED_ASSIGNED_ORDER_ID = "2b2b2b2b-2b2b-2b2b-2b2b-2b2b2b2b2b2b";
    private static final String SEEDED_SUCCESS_ORDER_ID = "1a1a1a1a-1a1a-1a1a-1a1a-1a1a1a1a1a1a";
    private static final String SEEDED_REVIEW_ID = "84848484-8484-8484-8484-848484848484";
    private static final String SEEDED_NOTIFICATION_ID = "90909090-9090-9090-9090-909090909090";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TokenPort tokenPort;

    @Autowired
    private UserAccountRepository userAccountRepository;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Test
    void shouldInvokeEveryDocumentedRouteOnLiveServer() throws Exception {
        org.mockito.Mockito.doReturn("Test address").when(geo).reverseGeocodeVi(10.77, 106.70);
        JsonNode openApi = request("GET", "/v3/api-docs", null, null).bodyJson;
        Set<String> expectedOperations = extractOperations(openApi);

        AuthContext auth = authenticateSeedUsers();

        Set<String> executedOperations = new LinkedHashSet<>();
        for (String operation : expectedOperations) {
                        try {
                                executeOperation(operation, auth);
                        } catch (AssertionError ex) {
                                fail("Operation failed: " + operation + " -> " + ex.getMessage());
                        }
            executedOperations.add(operation);
        }

        Set<String> missing = new LinkedHashSet<>(expectedOperations);
        missing.removeAll(executedOperations);
        assertTrue(missing.isEmpty(), "OpenAPI operations missing smoke calls: " + missing);
    }

    private void executeOperation(String operation, AuthContext auth) throws Exception {
        String randomId = UUID.randomUUID().toString();
        switch (operation) {
            case "GET /health/live" -> assertNot5xx(request("GET", "/health/live", null, null));
            case "GET /health/ready" -> assertNot5xx(request("GET", "/health/ready", null, null));

            case "POST /api/v1/auth/register" -> {
                String suffix = UUID.randomUUID().toString().substring(0, 8);
                String body = "{" +
                        "\"username\":\"smoke-" + suffix + "\"," +
                        "\"email\":\"smoke-" + suffix + "@example.com\"," +
                        "\"phoneNumber\":\"+8492" + suffix.substring(0, 6) + "\"," +
                        "\"fullName\":\"Smoke User\"," +
                        "\"password\":\"Strong@123\"," +
                        "\"role\":\"CUSTOMER\"}";
                assertNot5xx(request("POST", "/api/v1/auth/register", null, body));
            }
            case "POST /api/v1/auth/login" -> assertNot5xx(request("POST", "/api/v1/auth/login", null,
                    "{\"usernameOrEmail\":\"api_customer\",\"password\":\"" + PASSWORD + "\"}"));
            case "POST /api/v1/auth/refresh" -> assertNot5xx(request("POST", "/api/v1/auth/refresh", null,
                    "{\"refreshToken\":\"" + auth.customerRefresh + "\"}"));
            case "POST /api/v1/auth/forgot-password" -> assertNot5xx(request("POST", "/api/v1/auth/forgot-password", null,
                    "{\"email\":\"api_customer@foodya.local\"}"));
            case "POST /api/v1/auth/forgot-password/verify-otp" -> assertNot5xx(request("POST", "/api/v1/auth/forgot-password/verify-otp", null,
                    "{\"challengeToken\":\"invalid\",\"otp\":\"000000\"}"));
            case "POST /api/v1/auth/reset-password" -> assertNot5xx(request("POST", "/api/v1/auth/reset-password", null,
                    "{\"resetToken\":\"invalid\",\"newPassword\":\"Strong@1234\",\"confirmPassword\":\"Strong@1234\"}"));
            case "POST /api/v1/auth/logout" -> assertNot5xx(request("POST", "/api/v1/auth/logout", auth.customerAccess,
                    "{\"refreshToken\":\"" + auth.customerRefresh + "\"}"));
            case "POST /api/v1/auth/logout-all" -> assertNot5xx(request("POST", "/api/v1/auth/logout-all", auth.customerAccess, "{}"));

            case "GET /api/v1/me" -> assertNot5xx(request("GET", "/api/v1/me", auth.customerAccess, null));
            case "GET /api/v1/me/location-address" -> assertNot5xx(request("GET", "/api/v1/me/location-address?lat=10.77&lng=106.70", auth.customerAccess, null));
            case "PATCH /api/v1/me" -> assertNot5xx(request("PATCH", "/api/v1/me", auth.customerAccess,
                    "{\"fullName\":\"API Customer Updated\"}"));
            case "POST /api/v1/me/avatar" -> assertNot5xx(requestWithHeaders("POST", "/api/v1/me/avatar", auth.customerAccess,
                    "--boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"avatar.png\"\r\nContent-Type: image/png\r\n\r\nfake\r\n--boundary--",
                    Map.of("Content-Type", "multipart/form-data; boundary=boundary")));
            case "PUT /api/v1/me/password" -> assertNot5xx(request("PUT", "/api/v1/me/password", auth.customerAccess,
                    "{\"currentPassword\":\"Strong@123\",\"newPassword\":\"Strong@123!\",\"confirmPassword\":\"Strong@123!\"}"));

            case "GET /api/v1/restaurants" -> assertNot5xx(request("GET", "/api/v1/restaurants?page=0&size=5", null, null));
            case "GET /api/v1/restaurants/nearby" -> assertNot5xx(request("GET", "/api/v1/restaurants/nearby?lat=10.77&lng=106.70&radiusKm=0&page=0&size=5", null, null));
            case "GET /api/v1/restaurants/{id}" -> assertNot5xx(request("GET", "/api/v1/restaurants/" + SEEDED_RESTAURANT_ID, null, null));
            case "GET /api/v1/restaurants/{id}/menu-items" -> assertNot5xx(request("GET", "/api/v1/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-items", null, null));
            case "GET /api/v1/restaurants/{restaurantId}/reviews" -> assertNot5xx(request("GET", "/api/v1/restaurants/" + SEEDED_RESTAURANT_ID + "/reviews", null, null));

            case "GET /api/v1/customer/carts/active" -> assertNot5xx(request("GET", "/api/v1/customer/carts/active", auth.customerAccess, null));
            case "POST /api/v1/customer/carts/active/items" -> assertNot5xx(request("POST", "/api/v1/customer/carts/active/items", auth.customerAccess,
                    "{\"menuItemId\":\"" + SEEDED_MENU_ITEM_ID + "\",\"quantity\":1}"));
            case "PATCH /api/v1/customer/carts/active/items/{menuItemId}" -> assertNot5xx(request("PATCH", "/api/v1/customer/carts/active/items/" + SEEDED_MENU_ITEM_ID, auth.customerAccess,
                    "{\"quantity\":2}"));
            case "DELETE /api/v1/customer/carts/active/items/{menuItemId}" -> assertNot5xx(request("DELETE", "/api/v1/customer/carts/active/items/" + SEEDED_MENU_ITEM_ID, auth.customerAccess, null));
            case "DELETE /api/v1/customer/carts/active/items" -> assertNot5xx(request("DELETE", "/api/v1/customer/carts/active/items", null, null));

            case "POST /api/v1/customer/orders/review" -> assertNot5xx(request("POST", "/api/v1/customer/orders/review", auth.customerAccess,
                    "{}"));
            case "POST /api/v1/customer/orders" -> assertNot5xx(requestWithHeaders("POST", "/api/v1/customer/orders", auth.customerAccess,
                    "{}", Map.of("Idempotency-Key", "smoke-idem-" + UUID.randomUUID())));
            case "GET /api/v1/customer/orders" -> assertNot5xx(request("GET", "/api/v1/customer/orders", auth.customerAccess, null));
            case "GET /api/v1/customer/orders/{orderId}" -> assertNot5xx(request("GET", "/api/v1/customer/orders/" + SEEDED_SUCCESS_ORDER_ID, auth.customerAccess, null));
            case "POST /api/v1/customer/orders/{orderId}/cancel" -> assertNot5xx(request("POST", "/api/v1/customer/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/cancel", auth.customerAccess,
                    "{\"reason\":\"smoke cancel\"}"));
            case "GET /api/v1/customer/orders/{orderId}/tracking" -> assertNot5xx(request("GET", "/api/v1/customer/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/tracking", auth.customerAccess, null));
            case "POST /api/v1/customer/orders/{orderId}/reviews" -> assertNot5xx(request("POST", "/api/v1/customer/orders/" + SEEDED_SUCCESS_ORDER_ID + "/reviews", auth.customerAccess,
                    "{\"stars\":5,\"comment\":\"smoke review\"}"));

            case "POST /api/v1/customer/ai/chats" -> assertNot5xx(request("POST", "/api/v1/customer/ai/chats", auth.customerAccess,
                    "{\"prompt\":\"\",\"latitude\":10.77,\"longitude\":106.70}"));
            case "GET /api/v1/customer/ai/chats" -> assertNot5xx(request("GET", "/api/v1/customer/ai/chats", auth.customerAccess, null));

            case "GET /api/v1/notifications" -> assertNot5xx(request("GET", "/api/v1/notifications", auth.customerAccess, null));
            case "PATCH /api/v1/notifications/{id}/read" -> assertNot5xx(request("PATCH", "/api/v1/notifications/" + SEEDED_NOTIFICATION_ID + "/read", auth.customerAccess, "{}"));
            case "POST /api/v1/notifications/devices" -> assertNot5xx(request("POST", "/api/v1/notifications/devices", auth.customerAccess,
                    "{\"token\":\"fcm_token_smoke\",\"platform\":\"ANDROID\",\"deviceId\":\"device_1\",\"appVersion\":\"1.0.0\"}"));
            case "DELETE /api/v1/notifications/devices" -> assertNot5xx(requestWithHeaders("DELETE", "/api/v1/notifications/devices", auth.customerAccess,
                    "{\"token\":\"fcm_token_smoke\"}", Map.of()));

            case "POST /api/v1/merchant/restaurants" -> assertNot5xx(request("POST", "/api/v1/merchant/restaurants", auth.merchantAccess,
                    "{\"name\":\"Smoke Merchant Rest\",\"cuisineType\":\"Vietnamese\",\"description\":\"smoke\",\"addressLine\":\"1 smoke road\",\"latitude\":10.77,\"longitude\":106.70,\"maxDeliveryKm\":5.0}"));
            case "GET /api/v1/merchant/restaurants" -> assertNot5xx(request("GET", "/api/v1/merchant/restaurants", auth.merchantAccess, null));
            case "GET /api/v1/merchant/cuisine-types" -> assertNot5xx(request("GET", "/api/v1/merchant/cuisine-types", auth.merchantAccess, null));
            case "PATCH /api/v1/merchant/restaurants/{id}" -> assertNot5xx(request("PATCH", "/api/v1/merchant/restaurants/" + SEEDED_RESTAURANT_ID, auth.merchantAccess,
                    "{\"name\":\"API Smoke Bistro Updated\",\"isOpen\":true}"));
            case "POST /api/v1/merchant/restaurants/{id}/menu-categories" -> assertNot5xx(request("POST", "/api/v1/merchant/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-categories", auth.merchantAccess,
                    "{\"name\":\"Smoke Cat\",\"sortOrder\":2}"));
            case "GET /api/v1/merchant/restaurants/{id}/menu-categories" -> assertNot5xx(request("GET", "/api/v1/merchant/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-categories", auth.merchantAccess, null));
            case "PATCH /api/v1/merchant/menu-categories/{id}" -> assertNot5xx(request("PATCH", "/api/v1/merchant/menu-categories/" + SEEDED_CATEGORY_ID, auth.merchantAccess,
                    "{\"name\":\"Seed Main Updated\",\"sortOrder\":1}"));
            case "DELETE /api/v1/merchant/menu-categories/{id}" -> assertNot5xx(request("DELETE", "/api/v1/merchant/menu-categories/" + randomId, auth.merchantAccess, null));
            case "POST /api/v1/merchant/restaurants/{id}/menu-items" -> assertNot5xx(request("POST", "/api/v1/merchant/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-items", auth.merchantAccess,
                    "{\"categoryId\":\"" + SEEDED_CATEGORY_ID + "\",\"name\":\"Smoke New Item\",\"description\":\"smoke\",\"price\":55000}"));
            case "GET /api/v1/merchant/restaurants/{id}/menu-items" -> assertNot5xx(request("GET", "/api/v1/merchant/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-items", auth.merchantAccess, null));
            case "PATCH /api/v1/merchant/menu-items/{id}" -> assertNot5xx(request("PATCH", "/api/v1/merchant/menu-items/" + SEEDED_MENU_ITEM_ID, auth.merchantAccess,
                    "{\"name\":\"Seed Noodles Updated\",\"price\":92000}"));
            case "DELETE /api/v1/merchant/menu-items/{id}" -> assertNot5xx(request("DELETE", "/api/v1/merchant/menu-items/" + randomId, auth.merchantAccess, null));
            case "PATCH /api/v1/merchant/menu-items/{id}/availability" -> assertNot5xx(request("PATCH", "/api/v1/merchant/menu-items/" + SEEDED_MENU_ITEM_ID + "/availability", auth.merchantAccess,
                    "{\"isAvailable\":true}"));

            case "GET /api/v1/merchant/restaurants/{restaurantId}/orders" -> assertNot5xx(request("GET", "/api/v1/merchant/restaurants/" + SEEDED_RESTAURANT_ID + "/orders", auth.merchantAccess, null));
            case "GET /api/v1/merchant/orders/{orderId}" -> assertNot5xx(request("GET", "/api/v1/merchant/orders/" + SEEDED_ACCEPTED_ORDER_ID, auth.merchantAccess, null));
            case "PATCH /api/v1/merchant/orders/{orderId}/status" -> assertNot5xx(request("PATCH", "/api/v1/merchant/orders/" + SEEDED_ACCEPTED_ORDER_ID + "/status", auth.merchantAccess,
                    "{\"status\":\"ACCEPTED\"}"));

            case "PATCH /api/v1/merchant/reviews/{reviewId}/response" -> assertNot5xx(request("PATCH", "/api/v1/merchant/reviews/" + SEEDED_REVIEW_ID + "/response", auth.merchantAccess,
                    "{\"response\":\"Thanks from smoke suite\"}"));
            case "POST /api/v1/merchant/reviews/{reviewId}/replies" -> assertNot5xx(request("POST", "/api/v1/merchant/reviews/" + SEEDED_REVIEW_ID + "/replies", auth.merchantAccess,
                    "{\"response\":\"Smoke reply\"}"));
            case "PATCH /api/v1/merchant/review-replies/{id}" -> assertNot5xx(request("PATCH", "/api/v1/merchant/review-replies/" + randomId, auth.merchantAccess,
                    "{\"response\":\"Smoke update\"}"));

            case "GET /api/v1/delivery/orders/assignments" -> assertNot5xx(request("GET", "/api/v1/delivery/orders/assignments", auth.deliveryAccess, null));
            case "POST /api/v1/delivery/orders/{orderId}/accept" -> assertNot5xx(request("POST", "/api/v1/delivery/orders/" + SEEDED_ACCEPTED_ORDER_ID + "/accept", auth.deliveryAccess, "{}"));
            case "PATCH /api/v1/delivery/orders/{orderId}/status" -> assertNot5xx(request("PATCH", "/api/v1/delivery/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/status", auth.deliveryAccess,
                    "{\"status\":\"DELIVERING\"}"));
            case "POST /api/v1/delivery/orders/{orderId}/tracking-points" -> assertNot5xx(request("POST", "/api/v1/delivery/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/tracking-points", auth.deliveryAccess,
                    "{\"lat\":10.776,\"lng\":106.701,\"recordedAt\":\"2026-03-31T10:00:00Z\"}"));
            case "POST /api/v1/delivery/orders/{orderId}/locations" -> assertNot5xx(request("POST", "/api/v1/delivery/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/locations", auth.deliveryAccess,
                    "{\"lat\":10.777,\"lng\":106.702,\"recordedAt\":\"2026-03-31T10:05:00Z\"}"));

            // Phase 2: Driver Lifecycle (Grab-style toggle)
            case "POST /api/v1/delivery/status/online" -> assertNot5xx(request("POST", "/api/v1/delivery/status/online", auth.deliveryAccess, null));
            case "POST /api/v1/delivery/status/offline" -> assertNot5xx(request("POST", "/api/v1/delivery/status/offline", auth.deliveryAccess, null));
            case "GET /api/v1/delivery/status" -> assertNot5xx(request("GET", "/api/v1/delivery/status", auth.deliveryAccess, null));
            case "PUT /api/v1/delivery/status/location" -> assertNot5xx(request("PUT", "/api/v1/delivery/status/location", auth.deliveryAccess,
                    "{\"lat\":10.776,\"lng\":106.701}"));

            // Phase 5: Order Batching
            case "GET /api/v1/delivery/batches/active" -> assertNot5xx(request("GET", "/api/v1/delivery/batches/active", auth.deliveryAccess, null));
            case "GET /api/v1/delivery/batches/{batchId}" -> assertNot5xx(request("GET", "/api/v1/delivery/batches/" + randomId, auth.deliveryAccess, null));
            case "POST /api/v1/delivery/batches/{batchId}/orders/{orderId}/pickup" -> assertNot5xx(request("POST", "/api/v1/delivery/batches/" + randomId + "/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/pickup", auth.deliveryAccess, null));
            case "POST /api/v1/delivery/batches/{batchId}/orders/{orderId}/fail" -> assertNot5xx(request("POST", "/api/v1/delivery/batches/" + randomId + "/orders/" + randomId + "/fail?reason=smoke", auth.deliveryAccess, null));
            case "POST /api/v1/delivery/orders/{orderId}/reject" -> assertNot5xx(request("POST", "/api/v1/delivery/orders/" + randomId + "/reject", auth.deliveryAccess, null));
            case "GET /api/v1/admin/wallets" -> assertNot5xx(request("GET",
                    "/api/v1/admin/wallets", auth.adminAccess, null));
            case "GET /api/v1/admin/wallets/{ownerUserId}/transactions" -> assertNot5xx(request("GET",
                    "/api/v1/admin/wallets/" + randomId + "/transactions?walletType=CUSTOMER", auth.adminAccess, null));
            case "GET /api/v1/admin/wallet-withdrawals" -> assertNot5xx(request("GET",
                    "/api/v1/admin/wallet-withdrawals", auth.adminAccess, null));
            case "POST /api/v1/admin/wallet-withdrawals/{id}/begin-transfer" -> assertNot5xx(request("POST",
                    "/api/v1/admin/wallet-withdrawals/" + randomId + "/begin-transfer", auth.adminAccess, null));
            case "POST /api/v1/admin/wallet-withdrawals/{id}/pay" -> assertNot5xx(request("POST",
                    "/api/v1/admin/wallet-withdrawals/" + randomId + "/pay", auth.adminAccess, "{\"bankTransactionId\":\"smoke\",\"amount\":10000,\"bankCode\":\"TEST\",\"accountNumber\":\"001122\",\"accountName\":\"Test recipient\"}"));
            case "POST /api/v1/admin/wallet-withdrawals/{id}/reject" -> assertNot5xx(request("POST",
                    "/api/v1/admin/wallet-withdrawals/" + randomId + "/reject", auth.adminAccess, "{\"reason\":\"smoke\"}"));
            case "GET /api/v1/admin/orders/{id}" -> assertNot5xx(request("GET",
                    "/api/v1/admin/orders/" + randomId, auth.adminAccess, null));
            case "GET /api/v1/customer/wallet" -> assertNot5xx(request("GET",
                    "/api/v1/customer/wallet", auth.customerAccess, null));
            case "GET /api/v1/customer/wallet/transactions" -> assertNot5xx(request("GET",
                    "/api/v1/customer/wallet/transactions", auth.customerAccess, null));
            case "GET /api/v1/customer/wallet/withdrawals" -> assertNot5xx(request("GET",
                    "/api/v1/customer/wallet/withdrawals", auth.customerAccess, null));
            case "POST /api/v1/customer/wallet/withdrawals" -> assertNot5xx(request("POST",
                    "/api/v1/customer/wallet/withdrawals", auth.customerAccess, "{\"amount\":10000,\"bankCode\":\"TEST\",\"bankName\":\"Test\",\"accountName\":\"Test\",\"accountNumber\":\"123\"}"));
            case "POST /api/v1/customer/wallet/withdrawals/{id}/cancel" -> assertNot5xx(request("POST",
                    "/api/v1/customer/wallet/withdrawals/" + randomId + "/cancel", auth.customerAccess, null));
            case "POST /api/v1/delivery/wallet/main/transfer-to-advance" -> assertNot5xx(request("POST",
                    "/api/v1/delivery/wallet/main/transfer-to-advance", auth.deliveryAccess, "{\"amount\":10000}"));
            case "POST /api/v1/delivery/wallet/advance/transfer-to-main" -> assertNot5xx(request("POST",
                    "/api/v1/delivery/wallet/advance/transfer-to-main", auth.deliveryAccess, "{\"amount\":10000}"));
            case "POST /api/v1/delivery/wallet/advance/top-ups" -> assertNot5xx(request("POST",
                    "/api/v1/delivery/wallet/advance/top-ups", auth.deliveryAccess, "{\"amount\":10000}"));
            case "GET /api/v1/delivery/wallet" -> assertNot5xx(request("GET",
                    "/api/v1/delivery/wallet", auth.deliveryAccess, null));
            case "GET /api/v1/delivery/wallet/transactions" -> assertNot5xx(request("GET",
                    "/api/v1/delivery/wallet/transactions?walletType=MAIN", auth.deliveryAccess, null));
            case "GET /api/v1/delivery/wallet/withdrawals" -> assertNot5xx(request("GET",
                    "/api/v1/delivery/wallet/withdrawals", auth.deliveryAccess, null));
            case "POST /api/v1/delivery/wallet/withdrawals" -> assertNot5xx(request("POST",
                    "/api/v1/delivery/wallet/withdrawals", auth.deliveryAccess, "{\"amount\":10000,\"bankCode\":\"TEST\",\"bankName\":\"Test\",\"accountName\":\"Test\",\"accountNumber\":\"123\"}"));
            case "POST /api/v1/delivery/wallet/withdrawals/{id}/cancel" -> assertNot5xx(request("POST",
                    "/api/v1/delivery/wallet/withdrawals/" + randomId + "/cancel", auth.deliveryAccess, null));
            case "GET /api/v1/merchant/wallet" -> assertNot5xx(request("GET",
                    "/api/v1/merchant/wallet", auth.merchantAccess, null));
            case "GET /api/v1/merchant/wallet/transactions" -> assertNot5xx(request("GET",
                    "/api/v1/merchant/wallet/transactions", auth.merchantAccess, null));
            case "GET /api/v1/merchant/wallet/withdrawals" -> assertNot5xx(request("GET",
                    "/api/v1/merchant/wallet/withdrawals", auth.merchantAccess, null));
            case "POST /api/v1/merchant/wallet/withdrawals" -> assertNot5xx(request("POST",
                    "/api/v1/merchant/wallet/withdrawals", auth.merchantAccess, "{\"amount\":10000,\"bankCode\":\"TEST\",\"bankName\":\"Test\",\"accountName\":\"Test\",\"accountNumber\":\"123\"}"));
            case "POST /api/v1/merchant/wallet/withdrawals/{id}/cancel" -> assertNot5xx(request("POST",
                    "/api/v1/merchant/wallet/withdrawals/" + randomId + "/cancel", auth.merchantAccess, null));

            case "GET /api/v1/admin/settlements/pending" -> assertNot5xx(request("GET", "/api/v1/admin/settlements/pending?payeeType=MERCHANT", auth.adminAccess, null));
            case "GET /api/v1/admin/settlements/pending/{payeeType}/{payeeUserId}" -> assertNot5xx(request("GET", "/api/v1/admin/settlements/pending/DRIVER/" + randomId, auth.adminAccess, null));
            case "POST /api/v1/admin/settlements/{payeeType}/{payeeUserId}/settle" -> assertNot5xx(request("POST", "/api/v1/admin/settlements/MERCHANT/" + randomId + "/settle", auth.adminAccess, "{}"));
            case "GET /api/v1/admin/settlements" -> assertNot5xx(request("GET", "/api/v1/admin/settlements", auth.adminAccess, null));
            case "GET /api/v1/admin/settlements/{settlementId}" -> assertNot5xx(request("GET", "/api/v1/admin/settlements/" + randomId, auth.adminAccess, null));
            case "GET /api/v1/merchant/settlements/pending" -> assertNot5xx(request("GET", "/api/v1/merchant/settlements/pending", auth.merchantAccess, null));
            case "GET /api/v1/merchant/settlements" -> assertNot5xx(request("GET", "/api/v1/merchant/settlements", auth.merchantAccess, null));
            case "GET /api/v1/delivery/settlements/pending" -> assertNot5xx(request("GET", "/api/v1/delivery/settlements/pending", auth.deliveryAccess, null));
            case "GET /api/v1/delivery/settlements" -> assertNot5xx(request("GET", "/api/v1/delivery/settlements", auth.deliveryAccess, null));
            case "GET /api/v1/delivery/earnings" -> assertNot5xx(request("GET", "/api/v1/delivery/earnings", auth.deliveryAccess, null));
            case "POST /api/v1/merchant/orders/{orderId}/reject" -> assertNot5xx(request("POST", "/api/v1/merchant/orders/" + randomId + "/reject", auth.merchantAccess,
                    "{\"reason\":\"smoke reject\"}"));
            case "POST /api/v1/admin/orders/{orderId}/refund" -> assertNot5xx(request("POST", "/api/v1/admin/orders/" + randomId + "/refund", auth.adminAccess,
                    "{\"reason\":\"smoke refund\"}"));
            case "POST /api/v1/delivery/batches/{batchId}/orders/{orderId}/delivery" -> assertNot5xx(request("POST", "/api/v1/delivery/batches/" + randomId + "/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/delivery", auth.deliveryAccess, null));
            case "GET /api/v1/customer/orders/{orderId}/batch-info" -> assertNot5xx(request("GET", "/api/v1/customer/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/batch-info", auth.customerAccess, null));
            case "GET /api/v1/customer/orders/{orderId}/route" -> assertNot5xx(request("GET", "/api/v1/customer/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/route", auth.customerAccess, null));
            case "POST /api/v1/customer/orders/{orderId}/pay" -> assertNot5xx(request("POST", "/api/v1/customer/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/pay", auth.customerAccess,
                    "{\"paymentMethod\":\"SEPAY_QR\"}"));
            case "GET /api/v1/customer/orders/{orderId}/payment-status" -> assertNot5xx(request("GET", "/api/v1/customer/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/payment-status", auth.customerAccess, null));
            case "GET /api/v1/payments/sepay/checkout/{ref}" -> assertNot5xx(request("GET", "/api/v1/payments/sepay/checkout/unknown", null, null));
            case "GET /api/v1/payments/sepay/return/{ref}" -> assertNot5xx(request("GET", "/api/v1/payments/sepay/return/unknown", null, null));
            case "POST /api/v1/payments/sepay/ipn" -> assertNot5xx(request("POST", "/api/v1/payments/sepay/ipn", null, "{}"));
            case "POST /api/v1/payouts/sepay/callback" -> assertNot5xx(request("POST", "/api/v1/payouts/sepay/callback", null, "{}"));
            case "POST /api/v1/admin/wallet-withdrawals/{id}/sepay" -> assertNot5xx(request("POST", "/api/v1/admin/wallet-withdrawals/" + randomId + "/sepay", auth.adminAccess, null));
            case "POST /api/v1/payments/sepay/callback" -> assertNot5xx(request("POST", "/api/v1/payments/sepay/callback", null, "{}"));
            case "GET /api/v1/delivery/orders/{orderId}/route" -> assertNot5xx(request("GET", "/api/v1/delivery/orders/" + SEEDED_ASSIGNED_ORDER_ID + "/route", auth.deliveryAccess, null));
            case "GET /api/v1/admin/batches" -> assertNot5xx(request("GET", "/api/v1/admin/batches", auth.adminAccess, null));
            case "GET /api/v1/admin/batches/{batchId}" -> assertNot5xx(request("GET", "/api/v1/admin/batches/" + randomId, auth.adminAccess, null));
            case "POST /api/v1/admin/batches/trigger-cycle" -> assertNot5xx(request("POST", "/api/v1/admin/batches/trigger-cycle", auth.adminAccess, null));
            case "POST /api/v1/admin/ai/rebuild-catalog-embeddings" -> assertNot5xx(request("POST", "/api/v1/admin/ai/rebuild-catalog-embeddings", auth.adminAccess, null));

            case "GET /api/v1/admin/restaurants" -> assertNot5xx(request("GET", "/api/v1/admin/restaurants", auth.adminAccess, null));
            case "GET /api/v1/admin/restaurants/{id}" -> assertNot5xx(request("GET", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID, auth.adminAccess, null));
            case "POST /api/v1/admin/restaurants" -> assertNot5xx(request("POST", "/api/v1/admin/restaurants", auth.adminAccess,
                    "{\"name\":\"Smoke Admin Rest\",\"cuisineType\":\"Vietnamese\",\"description\":\"smoke\",\"addressLine\":\"1 smoke rd\",\"latitude\":10.77,\"longitude\":106.70,\"maxDeliveryKm\":5.0}"));
            case "PUT /api/v1/admin/restaurants/{id}" -> assertNot5xx(request("PUT", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID, auth.adminAccess,
                    "{\"name\":\"Smoke Admin Rest Updated\",\"cuisineType\":\"Vietnamese\",\"description\":\"smoke\",\"addressLine\":\"1 smoke rd\",\"latitude\":10.77,\"longitude\":106.70,\"maxDeliveryKm\":5.0}"));
            case "POST /api/v1/admin/restaurants/{id}/approve" -> assertNot5xx(request("POST", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID + "/approve", auth.adminAccess, "{}"));
            case "POST /api/v1/admin/restaurants/{id}/reject" -> assertNot5xx(request("POST", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID + "/reject", auth.adminAccess, "{}"));
            case "DELETE /api/v1/admin/restaurants/{id}" -> assertNot5xx(request("DELETE", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID, auth.adminAccess, null));
            case "GET /api/v1/admin/orders" -> assertNot5xx(request("GET", "/api/v1/admin/orders", auth.adminAccess, null));
            case "GET /api/v1/admin/restaurants/{id}/menu-categories" -> assertNot5xx(request("GET", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-categories", auth.adminAccess, null));
            case "GET /api/v1/admin/menu-items" -> assertNot5xx(request("GET", "/api/v1/admin/menu-items", auth.adminAccess, null));
            case "POST /api/v1/admin/restaurants/{id}/menu-items" -> assertNot5xx(request("POST", "/api/v1/admin/restaurants/" + SEEDED_RESTAURANT_ID + "/menu-items", auth.adminAccess,
                    "{\"categoryId\":\"" + SEEDED_CATEGORY_ID + "\",\"name\":\"Admin Item\",\"description\":\"smoke\",\"price\":50000}"));
            case "PUT /api/v1/admin/menu-items/{id}" -> assertNot5xx(request("PUT", "/api/v1/admin/menu-items/" + SEEDED_MENU_ITEM_ID, auth.adminAccess,
                    "{\"categoryId\":\"" + SEEDED_CATEGORY_ID + "\",\"name\":\"Admin Item Updated\",\"description\":\"smoke\",\"price\":60000}"));
            case "PATCH /api/v1/admin/orders/{id}/status" -> assertNot5xx(request("PATCH", "/api/v1/admin/orders/" + SEEDED_ACCEPTED_ORDER_ID + "/status", auth.adminAccess,
                    "{\"status\":\"ASSIGNED\"}"));
            case "DELETE /api/v1/admin/orders/{id}" -> assertNot5xx(request("DELETE", "/api/v1/admin/orders/" + randomId, auth.adminAccess, null));
            case "DELETE /api/v1/admin/menu-items/{id}" -> assertNot5xx(request("DELETE", "/api/v1/admin/menu-items/" + randomId, auth.adminAccess, null));

            case "GET /api/v1/admin/category-taxonomies" -> assertNot5xx(request("GET", "/api/v1/admin/category-taxonomies", auth.adminAccess, null));
            case "POST /api/v1/admin/category-taxonomies" -> assertNot5xx(request("POST", "/api/v1/admin/category-taxonomies", auth.adminAccess,
                    "{\"code\":\"SMOKE_TAX\",\"name\":\"Smoke Tax\",\"description\":\"smoke\"}"));
            case "PUT /api/v1/admin/category-taxonomies/{code}" -> assertNot5xx(request("PUT", "/api/v1/admin/category-taxonomies/SMOKE_TAX", auth.adminAccess,
                    "{\"name\":\"Smoke Tax Updated\",\"description\":\"smoke\"}"));
            case "DELETE /api/v1/admin/category-taxonomies/{code}" -> assertNot5xx(request("DELETE", "/api/v1/admin/category-taxonomies/SMOKE_TAX", auth.adminAccess, null));

            case "GET /api/v1/admin/audit-logs" -> assertNot5xx(request("GET", "/api/v1/admin/audit-logs", auth.adminAccess, null));

            case "GET /api/v1/restaurants/category-taxonomies" -> assertNot5xx(request("GET", "/api/v1/restaurants/category-taxonomies", null, null));

            case "GET /api/v1/admin/users" -> assertNot5xx(request("GET", "/api/v1/admin/users", auth.adminAccess, null));
            case "GET /api/v1/admin/users/{id}" -> assertNot5xx(request("GET", "/api/v1/admin/users/" + auth.customerUserId, auth.adminAccess, null));
            case "POST /api/v1/admin/users" -> assertNot5xx(request("POST", "/api/v1/admin/users", auth.adminAccess,
                    "{\"username\":\"smoke_u_" + randomId.substring(0, 8) + "\",\"email\":\"smoke_u_" + randomId.substring(0, 8) + "@test.local\",\"phoneNumber\":\"+84901111999\",\"fullName\":\"Smoke U\",\"password\":\"Strong@123\",\"role\":\"CUSTOMER\",\"status\":\"ACTIVE\"}"));
            case "PUT /api/v1/admin/users/{id}" -> assertNot5xx(request("PUT", "/api/v1/admin/users/" + auth.customerUserId, auth.adminAccess,
                    "{\"username\":\"api_customer\",\"email\":\"api_customer@foodya.local\",\"phoneNumber\":\"+84900000000\",\"fullName\":\"Updated Customer\",\"role\":\"CUSTOMER\",\"status\":\"ACTIVE\"}"));
            case "POST /api/v1/admin/users/{id}/reset-password" -> assertNot5xx(request("POST", "/api/v1/admin/users/" + auth.customerUserId + "/reset-password", auth.adminAccess,
                    "{\"newPassword\":\"Strong@1234!\"}"));
            case "POST /api/v1/admin/users/{id}/lock" -> assertNot5xx(request("POST", "/api/v1/admin/users/" + auth.customerUserId + "/lock", auth.adminAccess, "{}"));
            case "POST /api/v1/admin/users/{id}/unlock" -> assertNot5xx(request("POST", "/api/v1/admin/users/" + auth.customerUserId + "/unlock", auth.adminAccess, "{}"));
            case "POST /api/v1/admin/users/{id}/approve" -> assertNot5xx(request("POST", "/api/v1/admin/users/" + auth.customerUserId + "/approve", auth.adminAccess, "{}"));
            case "DELETE /api/v1/admin/users/{id}" -> assertNot5xx(request("DELETE", "/api/v1/admin/users/" + randomId, auth.adminAccess, null));

            case "GET /api/v1/admin/notifications" -> assertNot5xx(request("GET", "/api/v1/admin/notifications", auth.adminAccess, null));
            case "GET /api/v1/admin/system-parameters" -> assertNot5xx(request("GET", "/api/v1/admin/system-parameters", auth.adminAccess, null));
            case "PUT /api/v1/admin/system-parameters/{key}" -> assertNot5xx(request("PUT", "/api/v1/admin/system-parameters/search.default_page_size", auth.adminAccess,
                    "{\"valueType\":\"NUMBER\",\"paramValue\":\"20\",\"runtimeApplicable\":true,\"description\":\"smoke set\"}"));
            case "PATCH /api/v1/admin/system-parameters/{key}" -> assertNot5xx(request("PATCH", "/api/v1/admin/system-parameters/search.default_page_size", auth.adminAccess,
                    "{\"paramValue\":\"21\"}"));

            case "GET /api/v1/admin/reports/revenue" -> assertNot5xx(request("GET", "/api/v1/admin/reports/revenue?period=MONTHLY", auth.adminAccess, null));
            case "GET /api/v1/merchant/reports/revenue" -> assertNot5xx(request("GET", "/api/v1/merchant/reports/revenue?period=MONTHLY", auth.merchantAccess, null));

            case "GET /api/v1/system/integrations/firebase-config" -> assertNot5xx(request("GET", "/api/v1/system/integrations/firebase-config", auth.adminAccess, null));
            case "GET /api/v1/system/integrations/supabase-config" -> assertNot5xx(request("GET", "/api/v1/system/integrations/supabase-config", auth.adminAccess, null));
            case "GET /api/v1/system/integrations/status" -> assertNot5xx(request("GET", "/api/v1/system/integrations/status", auth.adminAccess, null));

            default -> throw new IllegalStateException("Unhandled OpenAPI operation: " + operation);
        }
    }

    private AuthContext authenticateSeedUsers() throws Exception {
        ensureSeedUsersExist();
        TokenPair admin = issueSeedToken(UUID.fromString(SEEDED_ADMIN_USER_ID), "api_admin", UserRole.ADMIN);
        TokenPair merchant = issueSeedToken(UUID.fromString(SEEDED_MERCHANT_USER_ID), "api_merchant", UserRole.MERCHANT);
        TokenPair delivery = issueSeedToken(UUID.fromString(SEEDED_DELIVERY_USER_ID), "api_delivery", UserRole.DELIVERY);
        TokenPair customer = issueSeedToken(UUID.fromString(SEEDED_CUSTOMER_USER_ID), "api_customer", UserRole.CUSTOMER);
        return new AuthContext(
                admin.accessToken,
                merchant.accessToken,
                delivery.accessToken,
                customer.accessToken,
                customer.refreshToken,
                SEEDED_CUSTOMER_USER_ID
        );
    }

    private void ensureSeedUsersExist() {
        ensureSeedUser(UUID.fromString(SEEDED_ADMIN_USER_ID), "api_admin", "api_admin@foodya.local", "+84910000001", UserRole.ADMIN);
        ensureSeedUser(UUID.fromString(SEEDED_MERCHANT_USER_ID), "api_merchant", "api_merchant@foodya.local", "+84910000002", UserRole.MERCHANT);
        ensureSeedUser(UUID.fromString(SEEDED_DELIVERY_USER_ID), "api_delivery", "api_delivery@foodya.local", "+84910000003", UserRole.DELIVERY);
        ensureSeedUser(UUID.fromString(SEEDED_CUSTOMER_USER_ID), "api_customer", "api_customer@foodya.local", "+84910000004", UserRole.CUSTOMER);
    }

    private void ensureSeedUser(UUID id, String username, String email, String phone, UserRole role) {
        if (userAccountRepository.findById(id).isEmpty()) {
            UserAccountPersistenceModel entity = new UserAccountPersistenceModel();
            entity.setId(id);
            entity.setUsername(username);
            entity.setEmail(email);
            entity.setPhoneNumber(phone);
            entity.setFullName(username);
            entity.setPasswordHash("$2a$12$ToJ7.i/gko6YUDM69CynPOXQ6zEPG2PBteF/OUIYBTsejBctxW3bm");
            entity.setRole(role);
            entity.setStatus(UserStatus.ACTIVE);
            entity.setCreatedAt(OffsetDateTime.now());
            entity.setUpdatedAt(OffsetDateTime.now());
            userAccountRepository.save(entity);
        }
    }

    private TokenPair issueSeedToken(UUID userId, String username, UserRole role) {
        com.foodya.backend.domain.entities.UserAccount user = new com.foodya.backend.domain.entities.UserAccount();
        user.setId(userId);
        user.setUsername(username);
        user.setEmail(username + "@foodya.local");
        user.setPhoneNumber("+84900000000");
        user.setFullName(username);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        String access = tokenPort.issueAccessToken(user, UUID.randomUUID().toString());
        String refresh = tokenPort.issueRefreshToken(user, UUID.randomUUID().toString(), UUID.randomUUID().toString());
        assertNotNull(access, "Missing access token for " + username);
        assertNotNull(refresh, "Missing refresh token for " + username);
        return new TokenPair(access, refresh);
    }

    private Response request(String method, String path, String bearerToken, String jsonBody) throws IOException, InterruptedException {
        return requestWithHeaders(method, path, bearerToken, jsonBody, Map.of());
    }

    private Response requestWithHeaders(String method,
                                        String path,
                                        String bearerToken,
                                        String jsonBody,
                                        Map<String, String> headers) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json");

        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json");
        }
        headers.forEach(builder::header);

        HttpRequest.BodyPublisher publisher = jsonBody == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(jsonBody);

        HttpRequest request = builder.method(method.toUpperCase(Locale.ROOT), publisher).build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode json = null;
        if (response.body() != null && !response.body().isBlank() && response.body().trim().startsWith("{")) {
            json = objectMapper.readTree(response.body());
        }
                return new Response(response.statusCode(), response.body(), json);
    }

    private static Set<String> extractOperations(JsonNode openApi) {
        Set<String> operations = new LinkedHashSet<>();
        JsonNode paths = openApi.path("paths");
        paths.fieldNames().forEachRemaining(path -> {
            JsonNode pathNode = paths.path(path);
            pathNode.fieldNames().forEachRemaining(method -> {
                String m = method.toUpperCase(Locale.ROOT);
                if (Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD", "TRACE").contains(m)) {
                    operations.add(m + " " + path);
                }
            });
        });
        assertFalse(operations.isEmpty(), "No operations found in /v3/api-docs");
        return operations;
    }

    private static void assertNot5xx(Response response) {
        assertTrue(response.statusCode < 500,
                "Route invocation returned 5xx: " + response.statusCode + " body=" + response.body);
    }

    private record TokenPair(String accessToken, String refreshToken) {
    }

    private record AuthContext(String adminAccess,
                               String merchantAccess,
                               String deliveryAccess,
                               String customerAccess,
                               String customerRefresh,
                               String customerUserId) {
    }

    private static final class Response {
        private final int statusCode;
        private final String body;
        private final JsonNode bodyJson;

        private Response(int statusCode, String body, JsonNode bodyJson) {
            this.statusCode = statusCode;
            this.body = body;
            this.bodyJson = bodyJson;
        }
    }
}
