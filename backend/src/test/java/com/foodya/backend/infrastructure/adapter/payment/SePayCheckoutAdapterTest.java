package com.foodya.backend.infrastructure.adapter.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentInitRequest;
import com.foodya.backend.application.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class SePayCheckoutAdapterTest {
    private final SePayCheckoutAdapter adapter = new SePayCheckoutAdapter(
            new ObjectMapper(),true,"SP-TEST-DEMO","spsk_test_fixture","test-ipn");

    private PaymentInitRequest order(String method) {
        return new PaymentInitRequest(UUID.randomUUID(),"DEMO",new BigDecimal("99000.00"),
                "Foodya món thử", "https://invalid.example","127.0.0.1", method);
    }

    @Test void signsOrderedFormWithoutClientRedirectOrSecrets() {
        String body = URLDecoder.decode(adapter.form(order("SEPAY"),"FDGTEST"), StandardCharsets.UTF_8);
        assertThat(body).startsWith("order_amount=99000&merchant=SP-TEST-DEMO&currency=VND&operation=PURCHASE")
                .contains("&order_description=Foodya món thử&order_invoice_number=FDGTEST&success_url=https://foodyahook.xuanhien.io.vn/")
                .doesNotContain("payment_method","invalid.example","spsk_test_fixture","test-ipn")
                .endsWith("&signature=BA4bU3/NqHYvwVA5I1noK62LD/sVqdfnomfjkzOUrQM=");
    }

    @Test void supportsAllThreeActiveChannels() {
        assertThat(adapter.form(order("SEPAY_CARD"),"A")).contains("payment_method=CARD&");
        assertThat(adapter.form(order("SEPAY_BANK_TRANSFER"),"A")).contains("payment_method=BANK_TRANSFER&");
        assertThat(adapter.form(order("SEPAY_NAPAS"),"A")).contains("payment_method=NAPAS_BANK_TRANSFER&");
    }

    @Test void rejectsLiveCredentialsBeforeAnyNetworkRequest() {
        var disabled = new SePayCheckoutAdapter(new ObjectMapper(),true,"LIVE","fixture","ipn");
        assertThatThrownBy(() -> disabled.initiate(order("SEPAY"))).isInstanceOf(ValidationException.class);
    }
}
