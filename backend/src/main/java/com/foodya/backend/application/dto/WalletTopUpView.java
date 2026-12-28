package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record WalletTopUpView(UUID topUpId, String paymentUrl, String transactionRef, BigDecimal amount) {}
