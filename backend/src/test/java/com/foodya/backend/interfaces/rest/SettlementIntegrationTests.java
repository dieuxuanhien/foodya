package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.ports.out.WalletPort;
import com.foodya.backend.application.ports.out.PaymentTransactionPort;
import com.foodya.backend.domain.entities.PaymentTransaction;
import com.foodya.backend.domain.value_objects.PaymentGateway;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.TokenPort;
import com.foodya.backend.domain.entities.Order;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.entities.UserAccount;
import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.value_objects.PaymentMethod;
import com.foodya.backend.domain.value_objects.PaymentStatus;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import com.foodya.backend.domain.value_objects.UserRole;
import com.foodya.backend.domain.value_objects.UserStatus;
import com.foodya.backend.infrastructure.mapper.OrderMapper;
import com.foodya.backend.infrastructure.mapper.RestaurantMapper;
import com.foodya.backend.infrastructure.mapper.UserAccountMapper;
import com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel;
import com.foodya.backend.infrastructure.repository.OrderRepository;
import com.foodya.backend.infrastructure.repository.RestaurantRepository;
import com.foodya.backend.infrastructure.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The historical settlement ledger is read-only. New payments go through wallets. */
@Transactional
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SettlementIntegrationTests {

    private static final Random RANDOM = new Random();

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderMapper orderMapper;
    @Autowired private RestaurantMapper restaurantMapper;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private WalletPort wallets;
    @Autowired private PaymentTransactionPort payments;
    @Autowired private TokenPort tokenService;
    @Autowired private GeoPort geoService;

    @Test
    void oldPayoutAndBalanceEndpointsCannotDoublePayWalletEarnings() throws Exception {
        UserAccount admin = seedUser("admin", UserRole.ADMIN);
        UserAccount merchant = seedUser("merchant", UserRole.MERCHANT);
        UserAccount driver = seedUser("driver", UserRole.DELIVERY);
        String auth = "Bearer " + token(admin);
        mockMvc.perform(get("/api/v1/admin/settlements/pending").param("payeeType", "MERCHANT")
                        .header("Authorization", auth)).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(get("/api/v1/admin/settlements/pending/DRIVER/{id}", driver.getId())
                        .header("Authorization", auth)).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(post("/api/v1/admin/settlements/MERCHANT/{id}/settle", merchant.getId())
                        .header("Authorization", auth)).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(get("/api/v1/admin/settlements").param("payeeType", "MERCHANT")
                        .param("payeeUserId", merchant.getId().toString()).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void codPickupDebitsAdvanceOnlyOnceAndFailureRestoresItWithoutReversingMerchant() throws Exception {
        UserAccount admin = seedUser("admin", UserRole.ADMIN);
        UserAccount merchant = seedUser("merchant", UserRole.MERCHANT);
        UserAccount driver = seedUser("driver", UserRole.DELIVERY);
        UserAccount customer = seedUser("customer", UserRole.CUSTOMER);
        Restaurant restaurant = seedRestaurant(merchant);
        Order order = seedOrder(customer, restaurant, driver, OrderStatus.PREPARING, PaymentMethod.COD,
                PaymentStatus.UNPAID, "100000", "15000", "15000");
        String ref = UUID.randomUUID().toString();
        wallets.createAdvanceTopUp(driver.getId(), UUID.randomUUID(), new BigDecimal("120000"), ref);
        wallets.completeTopUp(ref, new BigDecimal("120000"), "BANK-" + ref);
        transition(admin, order, "DELIVERING");
        transition(admin, order, "DELIVERING");
        balance(driver, "ADVANCE", "20000");
        balance(merchant, "MERCHANT", "85000");
        transition(admin, order, "FAILED");
        balance(driver, "ADVANCE", "120000");
        balance(merchant, "MERCHANT", "85000");

        Order next = seedOrder(customer, restaurant, driver, OrderStatus.PREPARING, PaymentMethod.COD,
                PaymentStatus.UNPAID, "100000", "15000", "15000");
        transition(admin, next, "DELIVERING");
        transition(admin, next, "SUCCESS");
        balance(driver, "ADVANCE", "20000");
        balance(driver, "MAIN", "0");
        balance(merchant, "MERCHANT", "170000");
    }

    @Test
    void insufficientAdvancePreventsPickup() throws Exception {
        UserAccount admin = seedUser("admin", UserRole.ADMIN);
        UserAccount driver = seedUser("driver", UserRole.DELIVERY);
        Order order = seedOrder(seedUser("customer", UserRole.CUSTOMER), seedRestaurant(seedUser("merchant", UserRole.MERCHANT)),
                driver, OrderStatus.PREPARING, PaymentMethod.COD, PaymentStatus.UNPAID, "100000", "15000", "15000");
        mockMvc.perform(patch("/api/v1/admin/orders/{id}/status", order.getId())
                        .header("Authorization", "Bearer " + token(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERING\"}"))
                .andExpect(status().isConflict());
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void onlineOrderCreditsMerchantThenDriverAndRefundsCustomerOnceWithPartialBankPayout() throws Exception {
        UserAccount admin = seedUser("admin", UserRole.ADMIN);
        UserAccount merchant = seedUser("merchant", UserRole.MERCHANT);
        UserAccount customer = seedUser("customer", UserRole.CUSTOMER);
        UserAccount driver = seedUser("driver", UserRole.DELIVERY);
        Order order = seedOrder(customer, seedRestaurant(merchant), driver, OrderStatus.PREPARING,
                PaymentMethod.VNPAY, PaymentStatus.PAID, "100000", "15000", "15000");
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.VNPAY, PaymentGateway.VNPAY,
                "ORDER" + System.nanoTime(), 115000L, "https://example.test", "127.0.0.1");
        txn.markProcessing("https://example.test");
        txn.complete("BANK" + System.nanoTime(), "ok");
        payments.save(txn);
        transition(admin, order, "DELIVERING");
        balance(merchant, "MERCHANT", "85000");
        balance(driver, "MAIN", "0");
        transition(admin, order, "SUCCESS");
        balance(driver, "MAIN", "15000");
        String auth = "Bearer " + token(admin);
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/admin/orders/{id}/refund", order.getId())
                            .header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"customer complaint\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.refunded").value(true));
        }
        balance(customer, "CUSTOMER", "115000");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/v1/admin/users/{id}", customer.getId()).header("Authorization", auth))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/admin/wallets/{id}/transactions", customer.getId())
                        .param("walletType", "CUSTOMER").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].paymentTransactionId").value(txn.getId().toString()));
        mockMvc.perform(get("/api/v1/admin/wallets").param("ownerRole", "CUSTOMER").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].walletType").value("CUSTOMER"));
        String id = withdraw(customer, "customer", "customer-1");
        assertThat(withdraw(customer, "customer", "customer-1")).isEqualTo(id);
        balance(customer, "CUSTOMER", "105000");
        String url = "/api/v1/admin/wallet-withdrawals/" + id;
        mockMvc.perform(post(url + "/begin-transfer").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PROCESSING"));
        String receipt = """
                {"bankTransactionId":"TRANSFER-001","bankCode":"test","accountName":"TEST  RECIPIENT",
                 "accountNumber":"001122","amount":10000}
                """;
        mockMvc.perform(post(url + "/pay").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"bankTransactionId\":\"TRANSFER-001\"}"))
                .andExpect(status().is4xxClientError());
        for (String bad : java.util.List.of(receipt.replace("001122", "1122"), receipt.replace("10000", "11000"),
                receipt.replace("RECIPIENT", "OTHER"), receipt.replace("test", "OTHER"))) {
            mockMvc.perform(post(url + "/pay").header("Authorization", auth)
                            .contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isConflict());
        }
        mockMvc.perform(post(url + "/reject").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"unknown outcome\"}"))
                .andExpect(status().isConflict());
        balance(customer, "CUSTOMER", "105000");
        mockMvc.perform(get("/api/v1/customer/wallet/withdrawals").header("Authorization", "Bearer " + token(customer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("PROCESSING"))
                .andExpect(jsonPath("$.data[0].receiptId").isEmpty());
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post(url + "/pay").header("Authorization", auth)
                            .contentType(MediaType.APPLICATION_JSON).content(receipt))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAID"))
                    .andExpect(jsonPath("$.data.receiptId").isNotEmpty())
                    .andExpect(jsonPath("$.data.ownerUserId").value(customer.getId().toString()))
                    .andExpect(jsonPath("$.data.accountNumber").value("001122"))
                    .andExpect(jsonPath("$.data.processedBy").value(admin.getId().toString()))
                    .andExpect(jsonPath("$.data.bankTransactionId").value("TRANSFER-001"));
        }
        balance(customer, "CUSTOMER", "105000");
        String merchantRequest = withdraw(merchant, "merchant", "merchant-1");
        mockMvc.perform(post("/api/v1/admin/wallet-withdrawals/{id}/reject", merchantRequest)
                        .header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"unknown account\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REJECTED"));
        balance(merchant, "MERCHANT", "85000");

        // The bank reference belongs to the customer transfer. A second request stays
        // reserved until the operator establishes that this transfer was never made.
        String second = "/api/v1/admin/wallet-withdrawals/" + withdraw(merchant, "merchant", "merchant-2");
        mockMvc.perform(post(second + "/begin-transfer").header("Authorization", auth))
                .andExpect(status().isOk());
        mockMvc.perform(post(second + "/pay").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(receipt))
                .andExpect(status().isConflict());
        balance(merchant, "MERCHANT", "75000");
        mockMvc.perform(post(second + "/reject").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"bank confirmed no payment\",\"noTransferConfirmed\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REJECTED"));
        balance(merchant, "MERCHANT", "85000");
        String driverRequest = withdraw(driver, "delivery", "driver-1");
        mockMvc.perform(post("/api/v1/delivery/wallet/withdrawals/{id}/cancel", driverRequest)
                        .header("Authorization", "Bearer " + token(driver)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        balance(driver, "MAIN", "15000");
    }

    private String withdraw(UserAccount owner, String route, String key) throws Exception {
        String body = mockMvc.perform(post("/api/v1/" + route + "/wallet/withdrawals")
                        .header("Authorization", "Bearer " + token(owner)).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"amount":10000,"bankCode":"TEST","bankName":"Test Bank",
                                 "accountName":"Test recipient","accountNumber":"001122"}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).at("/data/requestId").asText();
    }

    private void balance(UserAccount owner, String type, String amount) {
        assertThat(wallets.listAccounts(null, owner.getId()).stream()
                .filter(w -> type.equals(w.walletType())).findFirst().orElseThrow().balance())
                .isEqualByComparingTo(amount);
    }

    private void transition(UserAccount admin, Order order, String target) throws Exception {
        mockMvc.perform(patch("/api/v1/admin/orders/{id}/status", order.getId())
                        .header("Authorization", "Bearer " + token(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + target + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(target));
    }

    @Test
    void onlyAdminsCanViewOrSettleBalances() throws Exception {
        UserAccount merchant = seedUser("merchant", UserRole.MERCHANT);
        UserAccount customer = seedUser("customer", UserRole.CUSTOMER);

        mockMvc.perform(post("/api/v1/admin/settlements/MERCHANT/{id}/settle", merchant.getId())
                        .header("Authorization", "Bearer " + token(merchant)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/settlements/pending").param("payeeType", "MERCHANT")
                        .header("Authorization", "Bearer " + token(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void anUnknownPayeeTypeIsAValidationErrorNotAServerError() throws Exception {
        UserAccount admin = seedUser("admin", UserRole.ADMIN);

        mockMvc.perform(get("/api/v1/admin/settlements/pending").param("payeeType", "CUSTOMER")
                        .header("Authorization", "Bearer " + token(admin)))
                .andExpect(status().isUnprocessableEntity());
    }

    // ----------------------------------------------------------------- helpers

    private String token(UserAccount user) {
        return tokenService.issueAccessToken(user, UUID.randomUUID().toString());
    }

    private UserAccount seedUser(String stem, UserRole role) {
        String unique = stem + "-" + UUID.randomUUID().toString().substring(0, 8);
        UserAccountPersistenceModel user = new UserAccountPersistenceModel();
        user.setUsername(unique);
        user.setEmail(unique + "@test.local");
        user.setPhoneNumber("+8490" + (1000000 + RANDOM.nextInt(9000000)));
        user.setFullName(stem + " person");
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash("$2a$10$abcdefghijklmnopqrstuv");
        UserAccount saved = new UserAccountMapper().toDomain(userAccountRepository.save(user));
        return saved;
    }

    private Restaurant seedRestaurant(UserAccount owner) {
        Restaurant restaurant = new Restaurant();
        restaurant.setOwnerUserId(owner.getId());
        restaurant.setName("Settle Store " + UUID.randomUUID().toString().substring(0, 6));
        restaurant.setCuisineType("Vietnamese");
        restaurant.setDescription("settlement test");
        restaurant.setAddressLine("123 Test Street");
        restaurant.setLatitude(new BigDecimal("10.7700000"));
        restaurant.setLongitude(new BigDecimal("106.7000000"));
        restaurant.setH3IndexRes9(geoService.h3Res9(10.77, 106.7));
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant.setOpen(true);
        restaurant.setMaxDeliveryKm(new BigDecimal("8.0"));
        Restaurant saved = restaurantMapper.toDomain(restaurantRepository.save(restaurantMapper.toPersistence(restaurant)));
        return saved;
    }

    private Order seedOrder(UserAccount customer, Restaurant restaurant, UserAccount driver, OrderStatus status,
                            PaymentMethod method, PaymentStatus paymentStatus,
                            String subtotal, String deliveryFee, String commission) {
        BigDecimal sub = new BigDecimal(subtotal);
        BigDecimal fee = new BigDecimal(deliveryFee);
        Order order = new Order();
        order.setOrderCode("ST-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14).toUpperCase());
        order.setCustomerUserId(customer.getId());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setRestaurantId(restaurant.getId());
        order.setDriverUserId(driver == null ? null : driver.getId());
        order.setStatus(status);
        order.setDeliveryAddress("10 Main St");
        order.setDeliveryLatitude(new BigDecimal("10.7800000"));
        order.setDeliveryLongitude(new BigDecimal("106.7100000"));
        order.setCustomerNote("none");
        order.setSubtotalAmount(sub);
        order.setDeliveryFee(fee);
        order.setTotalAmount(sub.add(fee));
        order.setPaymentMethod(method);
        order.setPaymentStatus(paymentStatus);
        order.setCommissionAmount(new BigDecimal(commission));
        order.setShippingFeeMarginAmount(BigDecimal.ZERO);
        order.setPlatformProfitAmount(new BigDecimal(commission));
        if (status == OrderStatus.SUCCESS) {
            order.setCompletedAt(OffsetDateTime.now());
        }
        Order saved = orderMapper.toDomain(orderRepository.saveAndFlush(orderMapper.toPersistence(order)));
        return saved;
    }
}
