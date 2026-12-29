package com.foodya.backend.application.dto;

import java.util.UUID;

/** Driver-facing labels for an order still assigned to the requested batch. */
public record BatchStopView(UUID orderId, String restaurantName, String deliveryAddress) {}
