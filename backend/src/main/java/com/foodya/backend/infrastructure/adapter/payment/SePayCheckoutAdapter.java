package com.foodya.backend.infrastructure.adapter.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.PaymentGatewayDtos.*;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.out.PaymentGatewayPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

import static java.nio.charset.StandardCharsets.UTF_8;

/** SePay Payment Gateway sandbox. The bank webhook has its own protocol and signing key. */
@Component
public class SePayCheckoutAdapter implements PaymentGatewayPort {
    private static final String HOST = "pay-sandbox.sepay.vn";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json;
    private final boolean sandbox;
    private final String merchant;
    private final String key;
    private final String ipnSecret;

    public SePayCheckoutAdapter(ObjectMapper json,
            @Value("${foodya.sepay.sandbox-enabled:false}") boolean sandbox,
            @Value("${foodya.sepay.merchant-id:}") String merchant,
            @Value("${foodya.sepay.secret-key:}") String key,
            @Value("${foodya.sepay.ipn-secret:}") String ipnSecret) {
        this.json = json;
        this.sandbox = sandbox;
        this.merchant = merchant;
        this.key = key;
        this.ipnSecret = ipnSecret;
    }

    @Override
    public PaymentInitResult initiate(PaymentInitRequest request) {
        if (!sandbox || !merchant.startsWith("SP-TEST-") || !key.startsWith("spsk_test_") || ipnSecret.isBlank()) {
            throw new ValidationException("SePay sandbox checkout is disabled", Map.of("paymentMethod","unavailable"));
        }
        String invoice = "FDG" + UUID.randomUUID().toString().replace("-", "").substring(0, 24).toUpperCase(Locale.ROOT);
        String body = form(request, invoice);
        HttpRequest post = HttpRequest.newBuilder(URI.create("https://" + HOST + "/v1/checkout/init"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(Duration.ofSeconds(12)).POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            var response = http.send(post, HttpResponse.BodyHandlers.discarding());
            var url = URI.create(response.headers().firstValue("Location").orElse(""));
            if (response.statusCode() != 302 || !"https".equals(url.getScheme()) || !HOST.equals(url.getAuthority())
                    || !"/v1/checkout".equals(url.getPath()) || url.getQuery() == null
                    || !Arrays.asList(url.getQuery().split("&")).contains("order_invoice_number=" + invoice)) {
                throw new ValidationException("SePay sandbox rejected checkout",
                        Map.of("gatewayStatus", String.valueOf(response.statusCode())));
            }
            return new PaymentInitResult(url.toString(), invoice, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("SePay checkout interrupted");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot reach SePay sandbox");
        }
    }

    String form(PaymentInitRequest request, String invoice) {
        // SePay signs unescaped values in this exact order, before form encoding.
        Map<String,String> fields = new LinkedHashMap<>();
        fields.put("order_amount", Long.toString(request.amount().longValueExact()));
        fields.put("merchant", merchant);
        fields.put("currency", "VND");
        fields.put("operation", "PURCHASE");
        fields.put("order_description", request.orderInfo());
        fields.put("order_invoice_number", invoice);
        switch (request.paymentMethod()) {
            case "SEPAY_CARD" -> fields.put("payment_method","CARD");
            case "SEPAY_NAPAS" -> fields.put("payment_method","NAPAS_BANK_TRANSFER");
            case "SEPAY_BANK_TRANSFER" -> fields.put("payment_method","BANK_TRANSFER");
            case "SEPAY" -> {} // Allow the buyer to choose on SePay.
            default -> throw new IllegalArgumentException("Unsupported checkout method");
        }
        String back = "https://foodyahook.xuanhien.io.vn/api/v1/payments/sepay/return/" + invoice;
        fields.put("success_url", back);
        fields.put("error_url", back);
        fields.put("cancel_url", back);
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(UTF_8), "HmacSHA256"));
            String signed = fields.entrySet().stream().map(e -> e.getKey()+"="+e.getValue()).collect(Collectors.joining(","));
            fields.put("signature", Base64.getEncoder().encodeToString(mac.doFinal(signed.getBytes(UTF_8))));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot sign SePay checkout", e);
        }
        return fields.entrySet().stream().map(e -> e.getKey()+"="+URLEncoder.encode(e.getValue(), UTF_8))
                .collect(Collectors.joining("&"));
    }

    @Override
    public PaymentVerifyResult verifyCallback(byte[] payload, String secret) {
        var invalid = new PaymentVerifyResult(false, false, null, null, "INVALID", null, null);
        if (!sandbox || ipnSecret.isBlank() || secret == null || payload == null || payload.length > 65536
                || !MessageDigest.isEqual(ipnSecret.getBytes(UTF_8), secret.getBytes(UTF_8))) return invalid;
        try {
            JsonNode body = json.readTree(payload);
            var order = body.path("order");
            var tx = body.path("transaction");
            String ref = order.path("order_invoice_number").asText("");
            String number = tx.path("transaction_id").asText("");
            if (!"ORDER_PAID".equals(body.path("notification_type").asText())
                    || !"CAPTURED".equals(order.path("order_status").asText())
                    || !"APPROVED".equals(tx.path("transaction_status").asText())
                    || !"PAYMENT".equals(tx.path("transaction_type").asText())
                    || !"VND".equals(order.path("order_currency").asText())
                    || !"VND".equals(tx.path("transaction_currency").asText())
                    || !ref.matches("FDG[A-F0-9]{24}") || number.isBlank() || number.length() > 100) return invalid;
            var amount = new BigDecimal(tx.path("transaction_amount").asText());
            if (amount.signum() <= 0 || amount.compareTo(new BigDecimal(order.path("order_amount").asText())) != 0)
                return invalid;
            return new PaymentVerifyResult(true, true, ref, number, "CAPTURED", amount, tx.path("payment_method").asText());
        } catch (IOException | NumberFormatException ex) {
            return invalid;
        }
    }
}
