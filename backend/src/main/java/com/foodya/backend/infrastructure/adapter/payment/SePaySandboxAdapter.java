package com.foodya.backend.infrastructure.adapter.payment;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentInitResult;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.out.SePayPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
public class SePaySandboxAdapter implements SePayPort {
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private final SecureRandom random = new SecureRandom();
    private final ObjectMapper json;
    private final boolean sandbox;
    private final String account;
    private final String secret;

    public SePaySandboxAdapter(ObjectMapper json,
            @Value("${foodya.sepay.sandbox-enabled:false}") boolean sandbox,
            @Value("${foodya.sepay.account:}") String account,
            @Value("${foodya.sepay.webhook-secret:}") String secret) {
        this.json = json;
        this.sandbox = sandbox;
        this.account = account;
        this.secret = secret;
    }

    @Override
    public boolean enabled() {
        return sandbox && account.matches("[A-Za-z0-9]{4,32}") && !secret.isBlank();
    }

    @Override
    public PaymentInitResult createQr(BigDecimal amount, boolean wallet) {
        if (!enabled()) {
            throw new ValidationException("SePay sandbox is not configured", Map.of("paymentMethod", "unavailable"));
        }
        if (amount.stripTrailingZeros().scale() > 0 || amount.compareTo(BigDecimal.valueOf(1000)) < 0
                || amount.compareTo(BigDecimal.valueOf(499000000)) > 0) {
            throw new ValidationException("Invalid SePay amount", Map.of("amount", "1000 to 499000000 whole VND"));
        }
        StringBuilder code = new StringBuilder(wallet ? "FDW" : "FDO");
        while (code.length() < 10) code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        String qr = "https://vietqr.app/img?bank=ACB&acc=" + account + "&amount=" + amount.longValueExact()
                + "&des=" + code + "&template=qronly";
        return new PaymentInitResult(qr, code.toString(), null);
    }

    @Override
    public Optional<SePayTransfer> verify(byte[] body, String timestamp, String signature) {
        if (!enabled() || !authenticated(secret,body,timestamp,signature)) return Optional.empty();
        try {
            JsonNode payload = json.readTree(body);
            String id = payload.path("id").asText("");
            if (!id.matches("[1-9][0-9]{0,18}")) return Optional.empty();
            String code = payload.path("code").asText("").trim().toUpperCase(Locale.ROOT);
            String rawAmount = payload.path("transferAmount").asText("");
            BigDecimal amount = rawAmount.matches("[0-9]{1,16}([.]0{1,2})?") ? new BigDecimal(rawAmount) : null;
            return Optional.of(new SePayTransfer("webhook:" + id, code.length() <= 64 ? code : "",
                    payload.path("referenceCode").asText(null), payload.path("transactionDate").asText(null),
                    amount, "in".equals(payload.path("transferType").asText()),
                    account.equals(payload.path("accountNumber").asText()) &&
                            "ACB".equalsIgnoreCase(payload.path("gateway").asText())));
        } catch (IOException | NumberFormatException ex) {
            return Optional.empty();
        }
    }

    static boolean authenticated(String secret, byte[] body, String timestamp, String signature) {
        if (secret == null || secret.isBlank() || body == null || body.length > 65536 || timestamp == null
                || !timestamp.matches("[0-9]{10}") || signature == null
                || !signature.matches("sha256=[0-9a-fA-F]{64}")
                || Math.abs(Instant.now().getEpochSecond() - Long.parseLong(timestamp)) > 300) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            return MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(signature.substring(7)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot validate SePay signature", ex);
        }
    }
}
