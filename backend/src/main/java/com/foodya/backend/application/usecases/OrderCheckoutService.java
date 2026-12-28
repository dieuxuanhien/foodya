package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.CreateOrderFromCartRequest;
import com.foodya.backend.application.dto.OrderCostReviewView;
import com.foodya.backend.application.dto.OrderCreatedView;
import com.foodya.backend.application.event.OrderNotificationEvent;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.in.OrderCheckoutUseCase;
import com.foodya.backend.application.ports.out.CartItemPort;
import com.foodya.backend.application.ports.out.CartPort;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Order;
import com.foodya.backend.domain.entities.OrderItem;
import com.foodya.backend.domain.entities.OrderPayment;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.application.ports.out.OrderEventPublisherPort;
import com.foodya.backend.application.ports.out.OrderCheckoutPort;
import com.foodya.backend.application.ports.out.RouteDistancePort;
import com.foodya.backend.application.ports.out.SystemParameterPort;
import com.foodya.backend.domain.entities.CartItem;
import com.foodya.backend.application.dto.WeatherData;
import com.foodya.backend.application.ports.out.DriverOnlineSessionPort;
import com.foodya.backend.application.ports.out.OrderManagementPort;
import com.foodya.backend.application.ports.out.WeatherContextPort;
import com.foodya.backend.application.usecases.pricing.DeliveryFeeCalculator;
import com.foodya.backend.application.usecases.pricing.DemandSurgeFeeModifier;
import com.foodya.backend.application.usecases.pricing.DistanceFeeModifier;
import com.foodya.backend.application.usecases.pricing.PricingSettings;
import com.foodya.backend.application.usecases.pricing.WeatherFeeModifier;
import com.foodya.backend.domain.value_objects.DeliveryFeeBreakdown;
import com.foodya.backend.domain.value_objects.DeliveryFeeContext;
import com.foodya.backend.domain.value_objects.FeeComponent;
import com.foodya.backend.domain.policies.DeliveryFeePolicy;
import com.foodya.backend.domain.services.OrderCodeGenerator;
import com.foodya.backend.domain.value_objects.CartStatus;
import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.value_objects.PaymentMethod;
import com.foodya.backend.domain.value_objects.PaymentStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;

public class OrderCheckoutService implements OrderCheckoutUseCase {

    private final OrderCheckoutPort orderCheckoutPort;
    private final CartPort cartPort;
    private final CartItemPort cartItemPort;
    private final RouteDistancePort routeDistancePort;
    private final SystemParameterPort systemParameterPort;
    private final OrderEventPublisherPort orderEventPublisherPort;
    private final WeatherContextPort weatherContextPort;
    private final DriverOnlineSessionPort driverOnlineSessionPort;
    private final OrderManagementPort orderManagementPort;

    public OrderCheckoutService(OrderCheckoutPort orderCheckoutPort,
                                CartPort cartPort,
                                CartItemPort cartItemPort,
                                RouteDistancePort routeDistancePort,
                                SystemParameterPort systemParameterPort,
                                OrderEventPublisherPort orderEventPublisherPort,
                                WeatherContextPort weatherContextPort,
                                DriverOnlineSessionPort driverOnlineSessionPort,
                                OrderManagementPort orderManagementPort) {
        this.orderCheckoutPort = orderCheckoutPort;
        this.cartPort = cartPort;
        this.cartItemPort = cartItemPort;
        this.routeDistancePort = routeDistancePort;
        this.systemParameterPort = systemParameterPort;
        this.orderEventPublisherPort = orderEventPublisherPort;
        this.weatherContextPort = weatherContextPort;
        this.driverOnlineSessionPort = driverOnlineSessionPort;
        this.orderManagementPort = orderManagementPort;
    }

    public OrderCostReviewView reviewCurrentCartCost(UUID customerUserId, CreateOrderFromCartRequest request) {
        CartCheckoutQuote quote = buildCartCheckoutQuote(customerUserId, request);
        return new OrderCostReviewView(
                quote.subtotal,
                quote.deliveryFee,
                quote.total,
                quote.commissionAmount,
                quote.shippingFeeMarginAmount,
                quote.platformProfitAmount,
                currencyCode(),
                quote.feeComponents.stream()
                        .map(c -> new com.foodya.backend.application.dto.OrderCostReviewView.FeeComponentView(
                                c.name(), c.label(), c.amount()))
                        .toList()
        );
    }

    public OrderCreatedView createOrder(UUID customerUserId,
                                        String idempotencyKey,
                                        CreateOrderFromCartRequest request) {
        String normalizedIdempotencyKey = normalizeIdempotencyKey(idempotencyKey);

        Order existing = orderCheckoutPort.findByCustomerUserIdAndIdempotencyKey(customerUserId, normalizedIdempotencyKey).orElse(null);
        if (existing != null) {
            return toView(existing);
        }

        CartCheckoutQuote quote = buildCartCheckoutQuote(customerUserId, request);

        Order order = Order.builder()
                .orderCode(OrderCodeGenerator.generateOrderCode())
                .customerUserId(customerUserId)
                .idempotencyKey(normalizedIdempotencyKey)
                .restaurantId(quote.restaurant.getId())
                .status(OrderStatus.PENDING)
                .deliveryAddress(request.deliveryAddress().trim())
                .deliveryLatitude(request.deliveryLatitude())
                .deliveryLongitude(request.deliveryLongitude())
                .customerNote(request.customerNote())
                .subtotalAmount(quote.subtotal)
                .deliveryFee(quote.deliveryFee)
                .totalAmount(quote.total)
                .paymentMethod(PaymentMethod.COD)
                .paymentStatus(PaymentStatus.UNPAID)
                .commissionAmount(quote.commissionAmount)
                .shippingFeeMarginAmount(quote.shippingFeeMarginAmount)
                .platformProfitAmount(quote.platformProfitAmount)
                .build();


        order.setFeeBreakdown(toJson(quote.feeComponents));
        Order savedOrder = orderCheckoutPort.saveOrder(order);

        for (OrderItem item : quote.orderItems) {
            item.setOrderId(savedOrder.getId());
        }
        orderCheckoutPort.saveOrderItems(quote.orderItems);

        OrderPayment payment = new OrderPayment();
        payment.setOrderId(savedOrder.getId());
        payment.setPaymentMethod(PaymentMethod.COD);
        payment.setPaymentStatus(PaymentStatus.UNPAID);
        payment.setAmount(savedOrder.getTotalAmount());
        orderCheckoutPort.saveOrderPayment(payment);

        orderEventPublisherPort.publishOrderNotification(new OrderNotificationEvent(
            savedOrder.getId(),
            savedOrder.getOrderCode(),
            savedOrder.getCustomerUserId(),
            quote.restaurant.getOwnerUserId(),
            null,
            savedOrder.getStatus(),
            "ORDER_CREATED",
            "New order " + savedOrder.getOrderCode(),
            "Order placed and awaiting merchant acceptance"
        ));

        return toView(savedOrder);
    }

    private CartCheckoutQuote buildCartCheckoutQuote(UUID customerUserId, CreateOrderFromCartRequest request) {
        requireText(request.deliveryAddress(), "deliveryAddress");
        requireNonNull(request.deliveryLatitude(), "deliveryLatitude");
        requireNonNull(request.deliveryLongitude(), "deliveryLongitude");

        var activeCart = cartPort.findByCustomerUserIdAndStatus(customerUserId, CartStatus.ACTIVE)
                .orElseThrow(() -> new ValidationException("active cart is required", Map.of("cart", "active cart not found")));

        List<CartItem> cartItems = cartItemPort.findByCartId(activeCart.getId());
        if (cartItems.isEmpty()) {
            throw new ValidationException("order items are required", Map.of("items", "current cart must not be empty"));
        }

        UUID restaurantId = activeCart.getRestaurantId();
        if (restaurantId == null) {
            UUID menuItemId = cartItems.get(0).getMenuItemId();
            MenuItem firstMenuItem = orderCheckoutPort.findMenuItemById(menuItemId)
                    .orElseThrow(() -> new NotFoundException("menu item not found"));
            restaurantId = firstMenuItem.getRestaurantId();
        }

        Restaurant restaurant = orderCheckoutPort.findActiveRestaurantById(restaurantId)
                .orElseThrow(() -> new NotFoundException("restaurant not found"));

        if (!restaurant.isOpen()) {
            throw new ValidationException("restaurant is closed", Map.of("restaurantId", "must be open"));
        }

        int currencyMinorUnit = intParam("currency.minor_unit", 0);
        RoundingMode roundingMode = roundingModeParam("currency.rounding_mode", "HALF_UP");

        List<OrderItem> orderItems = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;

        for (CartItem cartItem : cartItems) {
            if (cartItem.getQuantity() <= 0) {
                throw new ValidationException("invalid quantity", Map.of("quantity", "must be >= 1"));
            }

            MenuItem menuItem = orderCheckoutPort.findMenuItemById(cartItem.getMenuItemId())
                    .orElseThrow(() -> new NotFoundException("menu item not found"));

            if (!restaurantId.equals(menuItem.getRestaurantId())) {
                throw new ValidationException("multi-restaurant order is not allowed", Map.of("items", "all items must belong to one restaurant"));
            }
            assertMenuItemOrderable(menuItem);

            BigDecimal lineTotal = DeliveryFeePolicy.roundAmount(menuItem.getPrice().multiply(BigDecimal.valueOf(cartItem.getQuantity())), currencyMinorUnit, roundingMode);
            subtotal = subtotal.add(lineTotal);

            OrderItem line = new OrderItem();
            line.setMenuItemId(menuItem.getId());
            line.setMenuItemNameSnapshot(menuItem.getName());
            line.setUnitPriceSnapshot(menuItem.getPrice());
            line.setQuantity(cartItem.getQuantity());
            line.setLineTotal(lineTotal);
            orderItems.add(line);
        }

        BigDecimal routeDistanceKm = routeDistancePort.routeDistanceKm(
                restaurant.getLatitude().doubleValue(),
                restaurant.getLongitude().doubleValue(),
                request.deliveryLatitude().doubleValue(),
                request.deliveryLongitude().doubleValue()
        );

        BigDecimal maxDeliveryKm = decimalParam("shipping.max_delivery_km", BigDecimal.valueOf(15));
        if (routeDistanceKm.compareTo(restaurant.deliveryLimitKm(maxDeliveryKm)) > 0) {
            throw new ValidationException("delivery distance exceeds delivery limit",
                    Map.of("distanceKm", "must be within restaurant and platform limits"));
        }

        DeliveryFeeBreakdown feeBreakdown = calculateDeliveryFee(routeDistanceKm, restaurant);
        BigDecimal deliveryFee = feeBreakdown.totalFee();
        BigDecimal roundedSubtotal = DeliveryFeePolicy.roundAmount(subtotal, currencyMinorUnit, roundingMode);
        BigDecimal total = DeliveryFeePolicy.roundAmount(roundedSubtotal.add(deliveryFee), currencyMinorUnit, roundingMode);

        BigDecimal commissionRatePercent = decimalParam("finance.commission_rate_percent", BigDecimal.valueOf(15));
        BigDecimal shippingMarginRatePercent = decimalParam("finance.shipping_margin_rate_percent", BigDecimal.ZERO);

        BigDecimal commissionAmount = DeliveryFeePolicy.calculateCommission(roundedSubtotal, commissionRatePercent, currencyMinorUnit, roundingMode);
        BigDecimal shippingFeeMarginAmount = DeliveryFeePolicy.calculateShippingMargin(deliveryFee, shippingMarginRatePercent, currencyMinorUnit, roundingMode);
        BigDecimal platformProfitAmount = DeliveryFeePolicy.calculatePlatformProfit(commissionAmount, shippingFeeMarginAmount, currencyMinorUnit, roundingMode);

        return new CartCheckoutQuote(
                restaurant,
                orderItems,
                roundedSubtotal,
                deliveryFee,
                feeBreakdown.components(),
                total,
                commissionAmount,
                shippingFeeMarginAmount,
                platformProfitAmount
        );
    }

    private static BigDecimal round(BigDecimal value, int minorUnit, RoundingMode roundingMode) {
        return value.setScale(minorUnit, roundingMode);
    }

    /**
     * Builds the pricing chain for one checkout. Rebuilt per call so runtime system-parameter changes take
     * effect without a restart (the chain itself is stateless).
     */
    private DeliveryFeeBreakdown calculateDeliveryFee(BigDecimal routeDistanceKm, Restaurant restaurant) {
        PricingSettings settings = new PricingSettings(
                decimalParam("shipping.base_delivery_fee", PricingSettings.defaults().baseFee()),
                decimalParam("shipping.base_distance_km", PricingSettings.defaults().baseDistanceKm()),
                decimalParam("shipping.fee_per_km", PricingSettings.defaults().feePerKm()),
                decimalParam("pricing.max_delivery_fee", PricingSettings.defaults().maxDeliveryFee()),
                decimalParam("pricing.weather.rain_multiplier", PricingSettings.defaults().rainMultiplier()),
                decimalParam("pricing.weather.heavy_rain_multiplier", PricingSettings.defaults().heavyRainMultiplier()),
                decimalParam("pricing.weather.storm_multiplier", PricingSettings.defaults().stormMultiplier()),
                booleanParam("pricing.surge.enabled", false),
                decimalParam("pricing.surge.threshold_ratio", PricingSettings.defaults().surgeThresholdRatio()),
                decimalParam("pricing.surge.multiplier", PricingSettings.defaults().surgeMultiplier()),
                decimalParam("pricing.surge.max_multiplier", PricingSettings.defaults().surgeMaxMultiplier()));

        DeliveryFeeCalculator calculator = new DeliveryFeeCalculator(
                List.of(new DistanceFeeModifier(settings), new WeatherFeeModifier(settings),
                        new DemandSurgeFeeModifier(settings)), settings);

        WeatherData weatherData = weatherAt(restaurant);
        com.foodya.backend.domain.value_objects.WeatherConditions weather = weatherData == null
                ? com.foodya.backend.domain.value_objects.WeatherConditions.none()
                : new com.foodya.backend.domain.value_objects.WeatherConditions(
                        weatherData.weatherCode(), weatherData.weatherMain(), weatherData.isRaining());
        DeliveryFeeContext context = new DeliveryFeeContext(
                routeDistanceKm, weather, java.time.LocalDateTime.now(),
                settings.surgeEnabled() ? demandSupplyRatio(restaurant) : 0.0,
                restaurant.getLatitude() != null ? restaurant.getLatitude().doubleValue() : 0.0,
                restaurant.getLongitude() != null ? restaurant.getLongitude().doubleValue() : 0.0);
        return calculator.calculate(context);
    }

    /** Weather is advisory: any failure simply means no weather surcharge. */
    private WeatherData weatherAt(Restaurant restaurant) {
        if (restaurant.getLatitude() == null || restaurant.getLongitude() == null) {
            return null;
        }
        try {
            return weatherContextPort.getCurrentWeather(
                    restaurant.getLatitude().doubleValue(), restaurant.getLongitude().doubleValue()).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Eligible (unassigned) orders per available driver. 0 when there is no supply signal. */
    private double demandSupplyRatio(Restaurant restaurant) {
        try {
            String cell = restaurant.getH3IndexRes9();
            if (cell == null) {
                return 0.0;
            }
            long demand = orderManagementPort.findEligibleForBatching().size();
            long supply = driverOnlineSessionPort.findOnlineDriversInH3Cells(Set.of(cell)).size();
            return supply == 0 ? 0.0 : (double) demand / supply;
        } catch (RuntimeException ex) {
            return 0.0;
        }
    }

    private static String toJson(List<FeeComponent> components) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < components.size(); i++) {
            FeeComponent c = components.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"name\":\"").append(c.name())
              .append("\",\"label\":\"").append(c.label().replace("\"", "\\\""))
              .append("\",\"amount\":").append(c.amount().toPlainString()).append('}');
        }
        return sb.append(']').toString();
    }

    private boolean booleanParam(String key, boolean fallback) {
        return systemParameterPort.findById(key)
                .map(p -> p.getValue())
                .map(Boolean::parseBoolean)
                .orElse(fallback);
    }

    private BigDecimal decimalParam(String key, BigDecimal fallback) {
        return systemParameterPort.findById(key)
                .map(p -> p.getValue())
                .map(BigDecimal::new)
                .orElse(fallback);
    }

    private int intParam(String key, int fallback) {
        return systemParameterPort.findById(key)
                .map(p -> p.getValue())
                .map(Integer::parseInt)
                .orElse(fallback);
    }

    private RoundingMode roundingModeParam(String key, String fallback) {
        String value = systemParameterPort.findById(key)
                .map(p -> p.getValue())
                .orElse(fallback);
        return RoundingMode.valueOf(value);
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ValidationException("missing Idempotency-Key", Map.of("Idempotency-Key", "header is required"));
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.length() > 80) {
            throw new ValidationException("invalid Idempotency-Key", Map.of("Idempotency-Key", "must be <= 80 chars"));
        }
        return trimmed;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ValidationException("invalid " + field, Map.of(field, "must not be blank"));
        }
    }

    private static void requireNonNull(Object value, String field) {
        if (value == null) {
            throw new ValidationException("invalid " + field, Map.of(field, "must not be null"));
        }
    }

    private static void assertMenuItemOrderable(MenuItem menuItem) {
        if (!menuItem.isActive() || !menuItem.isAvailable() || menuItem.getDeletedAt() != null) {
            throw new ValidationException("menu item is not orderable", Map.of("menuItemId", "inactive or unavailable"));
        }
    }

    private String currencyCode() {
        return systemParameterPort.findById("currency.code")
                .map(p -> p.getValue())
                .orElse("VND");
    }

    private OrderCreatedView toView(Order order) {
        return new OrderCreatedView(
                order.getId(),
                order.getOrderCode(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getPaymentStatus(),
                order.getSubtotalAmount(),
                order.getDeliveryFee(),
                order.getTotalAmount(),
                order.getCommissionAmount(),
                order.getShippingFeeMarginAmount(),
                order.getPlatformProfitAmount(),
                currencyCode()
        );
    }

    private static final class CartCheckoutQuote {
        private final Restaurant restaurant;
        private final List<OrderItem> orderItems;
        private final BigDecimal subtotal;
        private final BigDecimal deliveryFee;
        private final List<FeeComponent> feeComponents;
        private final BigDecimal total;
        private final BigDecimal commissionAmount;
        private final BigDecimal shippingFeeMarginAmount;
        private final BigDecimal platformProfitAmount;

        private CartCheckoutQuote(Restaurant restaurant,
                                  List<OrderItem> orderItems,
                                  BigDecimal subtotal,
                                  BigDecimal deliveryFee,
                                  List<FeeComponent> feeComponents,
                                  BigDecimal total,
                                  BigDecimal commissionAmount,
                                  BigDecimal shippingFeeMarginAmount,
                                  BigDecimal platformProfitAmount) {
            this.restaurant = Objects.requireNonNull(restaurant);
            this.orderItems = List.copyOf(orderItems);
            this.subtotal = subtotal;
            this.deliveryFee = deliveryFee;
            this.feeComponents = feeComponents == null ? List.of() : List.copyOf(feeComponents);
            this.total = total;
            this.commissionAmount = commissionAmount;
            this.shippingFeeMarginAmount = shippingFeeMarginAmount;
            this.platformProfitAmount = platformProfitAmount;
        }
    }
}
