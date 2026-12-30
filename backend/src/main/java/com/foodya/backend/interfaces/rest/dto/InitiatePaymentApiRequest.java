package com.foodya.backend.interfaces.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record InitiatePaymentApiRequest(
        @NotBlank
        @Pattern(regexp = "COD|SEPAY|SEPAY_QR|SEPAY_CARD|SEPAY_NAPAS|SEPAY_BANK_TRANSFER", flags = Pattern.Flag.CASE_INSENSITIVE,
                message = "unsupported SePay method")
        String paymentMethod,
        String returnUrl
) {}
