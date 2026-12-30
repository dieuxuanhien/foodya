package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import com.foodya.backend.application.ports.out.TokenPort;
import com.foodya.backend.application.ports.in.PaymentUseCase;
import com.foodya.backend.application.ports.in.WalletUseCase;
import com.foodya.backend.infrastructure.adapter.payment.SePaySandboxAdapter;
import com.foodya.backend.domain.entities.UserAccount;
import com.foodya.backend.domain.value_objects.*;

import com.foodya.backend.infrastructure.mapper.UserAccountMapper;
import com.foodya.backend.infrastructure.persistence.models.*;
import com.foodya.backend.infrastructure.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import com.foodya.backend.application.ports.out.SePayPayoutPort;
import com.foodya.backend.application.usecases.SePayPayoutService;
import com.foodya.backend.application.exception.ConflictException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:foodya_payments;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "foodya.sepay.sandbox-enabled=true",
        "foodya.sepay.webhook-secret=fixture-hmac",
        "foodya.sepay.account=1234567890",
        "foodya.sepay.ipn-secret=fixture-ipn"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentIntegrationTests {

    @Autowired private com.foodya.backend.application.ports.out.PaymentTransactionPort transactions;
    @Autowired private com.foodya.backend.application.ports.out.WalletPort walletPort;
    @Autowired private com.foodya.backend.application.ports.out.PayoutJobsPort jobs;
    @Autowired private com.foodya.backend.application.ports.in.NotificationUseCase notifications;


    @Autowired private MockMvc mockMvc;
    @Autowired private TokenPort tokenService;
    @Autowired private UserAccountMapper userAccountMapper;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderManagementRepository orderManagementRepository;

    @Autowired private PaymentUseCase payments;
    @Autowired private WalletUseCase wallets;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    private static final String SEPAY_HOOK = "/api/v1/payments/sepay/callback";

    private UserAccount customer;
    private UUID orderId;

    @BeforeEach
    void setUp() {
        customer = seedUser("pay-cust", UserRole.CUSTOMER);

        RestaurantPersistenceModel restaurant = new RestaurantPersistenceModel();
        restaurant.setId(UUID.randomUUID());
        restaurant.setOwnerUserId(customer.getId());
        restaurant.setName("Pay Restaurant");
        restaurant.setCuisineType("vietnamese");
        restaurant.setAddressLine("1 Pay St");
        restaurant.setLatitude(new BigDecimal("10.762622"));
        restaurant.setLongitude(new BigDecimal("106.660172"));
        restaurant.setH3IndexRes9("8929a4825ffffff");
        restaurant.setMaxDeliveryKm(new BigDecimal("5.0"));
        restaurant.setStatus(RestaurantStatus.APPROVED);
        restaurant.setCreatedAt(OffsetDateTime.now());
        restaurant = restaurantRepository.save(restaurant);

        OrderPersistenceModel order = new OrderPersistenceModel();
        order.setId(UUID.randomUUID());
        order.setOrderCode("PAY-" + System.nanoTime());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setCustomerUserId(customer.getId());
        order.setRestaurantId(restaurant.getId());
        order.setStatus(OrderStatus.PENDING);
        order.setDeliveryAddress("2 Customer St");
        order.setDeliveryLatitude(new BigDecimal("10.772622"));
        order.setDeliveryLongitude(new BigDecimal("106.670172"));
        order.setSubtotalAmount(new BigDecimal("50000"));
        order.setDeliveryFee(new BigDecimal("15000"));
        order.setTotalAmount(new BigDecimal("65000"));
        order.setCommissionAmount(BigDecimal.ZERO);
        order.setShippingFeeMarginAmount(BigDecimal.ZERO);
        order.setPlatformProfitAmount(BigDecimal.ZERO);
        order.setPaymentMethod(PaymentMethod.COD);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setPlacedAt(OffsetDateTime.now());
        orderId = orderManagementRepository.save(order).getId();
    }

    @Test
    void initiateReturnsSandboxPaymentUrlAndStatusIsPending() throws Exception {
        String jwt = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/customer/orders/" + orderId + "/pay")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"SEPAY_QR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentUrl").value(
                        org.hamcrest.Matchers.startsWith("https://vietqr.app/img?")))
                .andExpect(jsonPath("$.data.transactionRef").isNotEmpty());

        mockMvc.perform(get("/api/v1/customer/orders/" + orderId + "/payment-status")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.transactionStatus").value("PROCESSING"))
                .andExpect(jsonPath("$.data.orderPaymentStatus").value("UNPAID"));
    }

    @Test
    void codInitiationIsRejected() throws Exception {
        String jwt = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());
        mockMvc.perform(post("/api/v1/customer/orders/" + orderId + "/pay")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    private String startQr() throws Exception {
        var jwt = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());
        String body = mockMvc.perform(post("/api/v1/customer/orders/" + orderId + "/pay")
                        .header("Authorization", "Bearer " + jwt).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"SEPAY_QR\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ref = com.jayway.jsonpath.JsonPath.read(body, "$.data.transactionRef");
        String url = com.jayway.jsonpath.JsonPath.read(body, "$.data.paymentUrl");
        assertThat(ref).matches("FDO[A-Z0-9]{7}");
        assertThat(url).startsWith("https://vietqr.app/img?").contains("amount=65000", "des=" + ref)
                .doesNotContain("fixture-hmac");
        return ref;
    }

    private static String event(int id, String code, int amount) {
        return """
                {"id":%d, "gateway":"ACB","accountNumber":"1234567890",
                 "transactionDate":"2026-12-30 19:01:02","referenceCode":"TEST%d",
                 "transferType":"in", "code":"%s","transferAmount":%d,"content":"đơn thử"}
                """.formatted(id, id, code, amount);
    }

    private static String sign(long timestamp, String raw) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("fixture-hmac".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal((timestamp + "." + raw).getBytes(StandardCharsets.UTF_8)));
    }

    private boolean receive(String body) throws Exception {
        long now = Instant.now().getEpochSecond();
        var result = mockMvc.perform(post(SEPAY_HOOK).contentType(MediaType.APPLICATION_JSON)
                        .header("X-SePay-Timestamp", now).header("X-SePay-Signature", sign(now, body))
                        .content(body)).andExpect(status().isOk()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.success");
    }

    @Test
    void sePayRejectsMissingSecretAlteredRawBodyAndExpiredSignatures() throws Exception {
        String body = event(101, startQr(), 65000);
        long now = Instant.now().getEpochSecond();
        var disabled = new SePaySandboxAdapter(new com.fasterxml.jackson.databind.ObjectMapper(), true, "1234567890", "");
        assertThat(disabled.verify(body.getBytes(StandardCharsets.UTF_8), Long.toString(now), sign(now, body))).isEmpty();
        for (long timestamp : new long[]{now, now - 400, now + 400}) {
            mockMvc.perform(post(SEPAY_HOOK).contentType(MediaType.APPLICATION_JSON)
                            .header("X-SePay-Timestamp", timestamp).header("X-SePay-Signature", sign(timestamp, body))
                            .content(timestamp == now ? body.trim() : body))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.success").value(false));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sepay_transfer_receipts WHERE event_id='webhook:101'",
                Integer.class)).isZero();
    }

    @Test
    void sePayValidatesTransferAndReplaysOriginalDecision() throws Exception {
        String code = startQr();
        assertThat(startQr()).isEqualTo(code);
        assertThat(receive(event(111, code, 64000))).isFalse();
        assertThat(receive(event(112, code, 66000))).isFalse();
        assertThat(receive(event(113, code, 65000).replace("1234567890", "2345678901"))).isFalse();
        assertThat(receive(event(114, code, 65000).replace("\"in\"", "\"out\""))).isFalse();
        assertThat(receive(event(115, "", 65000))).isFalse();
        assertThat(receive(event(116, "FDONOTREAL", 65000))).isFalse();
        assertThat(payments.getPaymentStatus(orderId, customer.getId()).orderPaymentStatus()).isEqualTo("UNPAID");
        assertThat(receive(event(117, code.toLowerCase(), 65000))).isTrue();
        assertThat(receive(event(118, code, 65000))).isFalse();
        assertThat(receive(event(117, code.toLowerCase(), 65000))).isTrue();
        assertThat(receive(event(111, code, 64000))).isFalse();
        var state = payments.getPaymentStatus(orderId, customer.getId());
        assertThat(state.paymentMethod()).isEqualTo("SEPAY");
        assertThat(state.orderPaymentStatus()).isEqualTo("PAID");
        assertThat(state.transactionStatus()).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sepay_transfer_receipts WHERE payment_code=? AND verdict='PAID'",
                Integer.class, code)).isOne();
    }

    @Test
    void sePaySerializesConcurrentCreditsAndRefundsOnceOnCancellation() throws Exception {
        String code = startQr();
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { start.await(); return receive(event(121, code, 65000)); });
            var b = pool.submit(() -> { start.await(); return receive(event(122, code, 65000)); });
            start.countDown();
            assertThat(a.get()).isNotEqualTo(b.get());
        }
        var order = orderManagementRepository.findById(orderId).orElseThrow();
        order.setStatus(OrderStatus.CANCELLED);
        orderManagementRepository.save(order);
        assertThat(payments.refundOrder(orderId, "system", "cancelled").refunded()).isTrue();
        assertThat(payments.refundOrder(orderId, "system", "again").refunded()).isTrue();
        assertThat(payments.getPaymentStatus(orderId, customer.getId()).orderPaymentStatus()).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("SELECT balance FROM wallet_accounts WHERE owner_user_id=? AND wallet_type='CUSTOMER'",
                BigDecimal.class, customer.getId())).isEqualByComparingTo("65000");
    }

    @Test
    void sePayDoesNotSettleClosedOrders() throws Exception {
        String code = startQr();
        var order = orderManagementRepository.findById(orderId).orElseThrow();
        order.setStatus(OrderStatus.CANCELLED);
        orderManagementRepository.save(order);
        assertThat(receive(event(131, code, 65000))).isFalse();
        assertThat(payments.getPaymentStatus(orderId, customer.getId()).orderPaymentStatus()).isEqualTo("UNPAID");
    }

    @Test
    void sePayApiAndWebhookIdentifySameTransferAcrossDifferentIds() throws Exception {
        String code = startQr();
        var transfer = new SePayTransfer("api:" + UUID.randomUUID(), code, "TEST141",
                "2026-12-30 19:01:02", BigDecimal.valueOf(65000), true, true);
        assertThat(payments.reconcileSePay(transfer)).isEqualTo(PaymentUseCase.TransferResult.ACCEPTED);
        assertThat(receive(event(141, code, 65000))).isTrue();
        assertThat(receive(event(141, code, 65000))).isTrue();
        assertThat(receive(event(142, code, 65000))).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sepay_transfer_receipts WHERE payment_code=? AND verdict='PAID'",
                Integer.class, code)).isOne();
    }

    @Test
    void sePayTopUpCreditsDriverOnce() throws Exception {
        var driver = seedUser("sepay-driver", UserRole.DELIVERY);
        var topup = wallets.createAdvanceTopUp(driver.getId(), BigDecimal.valueOf(65000), "127.0.0.1");
        assertThat(topup.transactionRef()).startsWith("FDW");
        assertThat(receive(event(151, topup.transactionRef(), 65000))).isTrue();
        assertThat(receive(event(151, topup.transactionRef(), 65000))).isTrue();
        assertThat(receive(event(152, topup.transactionRef(), 65000))).isFalse();
        assertThat(jdbc.queryForObject("SELECT balance FROM wallet_accounts WHERE owner_user_id=? AND wallet_type='ADVANCE'",
                BigDecimal.class, driver.getId())).isEqualByComparingTo("65000");
    }

    @Test
    void authenticatedCheckoutIpnSettlesOnceAndRedirectCannotConfirmPayment() throws Exception {
        String ref = "FDG1234567890ABCDEF12345678";
        var tx = com.foodya.backend.domain.entities.PaymentTransaction.create(orderId, PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, ref, 65000, null, null);
        tx.markProcessing("https://pay-sandbox.sepay.vn/v1/checkout?order_invoice_number="+ref);
        transactions.save(tx);
        String route = "/api/v1/payments/sepay/";
        String ipn = """
                {"notification_type":"ORDER_PAID","order":{"order_status":"CAPTURED","order_amount":"65000.00",
                "order_currency":"VND","order_invoice_number":"%s"},"transaction":{"transaction_id":"TEST123",
                "transaction_type":"PAYMENT","transaction_status":"APPROVED","transaction_currency":"VND",
                "transaction_amount":"65000","payment_method":"CARD"}}
                """.formatted(ref);
        mockMvc.perform(get(route+"checkout/"+ref)).andExpect(status().isFound());
        mockMvc.perform(get(route+"return/"+ref+"?status=success")).andExpect(status().isOk());
        mockMvc.perform(post(route+"ipn").contentType(MediaType.APPLICATION_JSON).content(ipn))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(route+"ipn").contentType(MediaType.APPLICATION_JSON).header("X-Secret-Key","fixture-ipn")
                .content(ipn.replace("65000","65001"))).andExpect(status().isUnprocessableEntity());
        for (String bad : new String[]{ipn.replace("VND","USD"),ipn.replace("APPROVED","FAILED"),
                ipn.replace("ORDER_PAID","TRANSACTION_VOID"),ipn.replace("65000.00","12000.00")}) {
            mockMvc.perform(post(route+"ipn").contentType(MediaType.APPLICATION_JSON)
                    .header("X-Secret-Key","fixture-ipn").content(bad)).andExpect(status().isUnauthorized());
        }
        assertThat(payments.getPaymentStatus(orderId, customer.getId()).orderPaymentStatus()).isEqualTo("UNPAID");
        for (int i=0; i<2; i++) {
            mockMvc.perform(post(route+"ipn").contentType(MediaType.APPLICATION_JSON)
                    .header("X-Secret-Key","fixture-ipn").content(ipn))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        }
        assertThat(payments.getPaymentStatus(orderId, customer.getId()).orderPaymentStatus()).isEqualTo("PAID");
        assertThat(payments.checkout(ref).url()).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_payments WHERE order_id=?", Integer.class,orderId)).isOne();
    }

    @Test
    void autoPayoutResumesAfterDebitWithoutDebitingAgainAndProtectsReservedFunds() {
        var admin = seedUser("pay-admin", UserRole.ADMIN);
        var driver = seedUser("pay-driver", UserRole.DELIVERY);
        BigDecimal amount = BigDecimal.valueOf(10000);
        var topUp = wallets.createAdvanceTopUp(driver.getId(), amount, "localhost");
        walletPort.completeTopUp(topUp.transactionRef(),amount,"fixture");
        walletPort.transferAdvanceToMain(driver.getId(),amount);
        var w = wallets.requestWithdrawal(driver.getId(),amount,"TPB","TPBank","DRIVER A","000001","test-1");
        var bank = mock(SePayPayoutPort.class);
        UUID src=UUID.randomUUID(), dest=UUID.randomUUID(), credit=UUID.randomUUID();
        when(bank.resolve(any())).thenReturn(new SePayPayoutPort.Route(
                new SePayPayoutPort.Bank(src,"123","Foodya",amount),
                new SePayPayoutPort.Bank(dest,"000001","DRIVER A",BigDecimal.ZERO)));
        when(bank.ensureTransfer(eq(src),anyString(),any(),eq(false))).thenReturn(UUID.randomUUID());
        when(bank.ensureTransfer(eq(dest),anyString(),any(),eq(true)))
                .thenThrow(new ConflictException("test interruption")).thenReturn(credit);
        var limited = new SePayPayoutService(walletPort,jobs,bank,notifications,"AUTO",BigDecimal.ONE,3,admin.getId());
        limited.runScheduled();
        assertThat(jobs.withdrawal(w.id()).status()).isEqualTo("PENDING");
        var payouts = new SePayPayoutService(walletPort,jobs,bank,notifications,"AUTO",amount,3,admin.getId());
        payouts.runScheduled();
        assertThat(jobs.withdrawal(w.id()).status()).isEqualTo("PROCESSING");
        assertThatThrownBy(() -> wallets.rejectWithdrawal(w.id(),"release",true,admin.getId()))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> wallets.payWithdrawal(w.id(),"made-up","",new TransferEvidence("TPB","000001","DRIVER A",amount),admin.getId()))
                .isInstanceOf(ConflictException.class);
        payouts.runScheduled();
        assertThat(jobs.withdrawal(w.id()).bankTransactionId()).isEqualTo("SEPAY-"+credit);
        assertThat(payouts.submit(w.id(),admin.getId()).status()).isEqualTo("PAID");
        verify(bank,times(1)).ensureTransfer(eq(src),anyString(),any(),eq(false));
        verify(bank,times(2)).ensureTransfer(eq(dest),anyString(),any(),eq(true));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wallet_transfer_receipts WHERE withdrawal_request_id=?",
                Integer.class,w.id())).isOne();
    }

    private UserAccount seedUser(String stem, UserRole role) {
        UserAccountPersistenceModel model = new UserAccountPersistenceModel();
        model.setUsername(stem + "-" + System.nanoTime());
        model.setEmail(stem + "-" + System.nanoTime() + "@test.local");
        model.setPhoneNumber("+8490" + String.format("%07d", Math.abs(System.nanoTime() % 10000000)));
        model.setFullName(stem);
        model.setRole(role);
        model.setStatus(UserStatus.ACTIVE);
        model.setPasswordHash("$2a$10$abcdefghijklmnopqrstuv");
        return userAccountMapper.toDomain(userAccountRepository.save(model));
    }
}
