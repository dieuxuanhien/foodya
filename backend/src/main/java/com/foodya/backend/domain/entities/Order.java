package com.foodya.backend.domain.entities;

import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.value_objects.PaymentMethod;
import com.foodya.backend.domain.value_objects.PaymentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * DOMAIN ENTITY: Order
 * 
 * This is a PURE domain entity with NO framework dependencies or annotations.
 * - All business logic and state transitions are here
 * - No persistence concerns (JPA, database mapping)
 * - Fully unit-testable without any framework
 * - Framework-independent and reusable across technologies
 * 
 * Persistence mapping is handled by:
 * - OrderPersistenceModel (in infrastructure/persistence/models/)
 * - OrderMapper (in infrastructure/persistence/mappers/)
 * 
 * This separation follows Clean Architecture's inward dependency principle:
 * Domain → no outer layer (framework) dependencies.
 */

@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    private static final List<OrderStatus> CANCELLABLE_BY_CUSTOMER = List.of(
            OrderStatus.PENDING,
            OrderStatus.ACCEPTED,
            OrderStatus.ASSIGNED
    );

    private static final List<OrderStatus> REJECTABLE_BY_MERCHANT = List.of(
            OrderStatus.PENDING,
            OrderStatus.ACCEPTED,
            OrderStatus.ASSIGNED,
            OrderStatus.PREPARING
    );

    /** Operator/system cancellations are allowed up to the moment the driver starts. */
    private static final List<OrderStatus> CANCELLABLE_BY_SYSTEM = List.of(
            OrderStatus.PENDING,
            OrderStatus.ACCEPTED,
            OrderStatus.ASSIGNED,
            OrderStatus.PREPARING
    );

    private UUID id;

    private String orderCode;

    private UUID customerUserId;

    private String idempotencyKey;

    private UUID restaurantId;

    private UUID driverUserId;

    private OrderStatus status;

    private String deliveryAddress;

    private BigDecimal deliveryLatitude;

    private BigDecimal deliveryLongitude;

    private String customerNote;
    private String feeBreakdown;


    private BigDecimal subtotalAmount;

    private BigDecimal deliveryFee;

    private BigDecimal totalAmount;

    private PaymentMethod paymentMethod;

    private PaymentStatus paymentStatus;

    private BigDecimal commissionAmount;

    private BigDecimal shippingFeeMarginAmount;

    private BigDecimal platformProfitAmount;

    private String cancelReason;

    private OffsetDateTime placedAt;

    private OffsetDateTime completedAt;

    private UUID batchId;

    private Integer batchPickupIndex;

    private Integer batchDeliveryIndex;

    private OffsetDateTime estimatedDeliveryAt;

    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (status == null) {
            status = OrderStatus.PENDING;
        }
        if (paymentMethod == null) {
            paymentMethod = PaymentMethod.COD;
        }
        if (paymentStatus == null) {
            paymentStatus = PaymentStatus.UNPAID;
        }
        if (placedAt == null) {
            placedAt = OffsetDateTime.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public void setOrderCode(String orderCode) {
        this.orderCode = orderCode;
    }

    public UUID getCustomerUserId() {
        return customerUserId;
    }

    public void setCustomerUserId(UUID customerUserId) {
        this.customerUserId = customerUserId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getRestaurantId() {
        return restaurantId;
    }

    public void setRestaurantId(UUID restaurantId) {
        this.restaurantId = restaurantId;
    }

    public UUID getDriverUserId() {
        return driverUserId;
    }

    public void setDriverUserId(UUID driverUserId) {
        this.driverUserId = driverUserId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public void cancelByCustomer(String reason) {
        if (!CANCELLABLE_BY_CUSTOMER.contains(status)) {
            throw invalidTransition("customer cancel");
        }
        status = OrderStatus.CANCELLED;
        if (reason != null && !reason.isBlank()) {
            cancelReason = reason.trim();
        }
    }

    /** System/operator cancellation (timeouts, no-driver, support action). */
    public void cancelBySystem(String reason) {
        if (!CANCELLABLE_BY_SYSTEM.contains(status)) {
            throw invalidTransition("system cancel");
        }
        status = OrderStatus.CANCELLED;
        if (reason != null && !reason.isBlank()) {
            cancelReason = reason.trim();
        }
    }

    public void merchantAccept() {
        requireStatus(OrderStatus.PENDING, "merchant accept");
        status = OrderStatus.ACCEPTED;
    }

    /**
     * Merchant rejects an order it cannot fulfil (out of stock, closing, wrong address, etc.).
     * Allowed before food preparation/delivery has started. Once the order has moved past
     * {@code PREPARING} the merchant must contact support and an admin cancels instead.
     */
    public void merchantReject(String reason) {
        if (!REJECTABLE_BY_MERCHANT.contains(status)) {
            throw invalidTransition("merchant reject");
        }
        status = OrderStatus.CANCELLED;
        if (reason != null && !reason.isBlank()) {
            cancelReason = reason.trim();
        }
    }

    /**
     * Kitchen started cooking. Valid before assignment and again after the batch scheduler assigned
     * a driver; the order stays async: the driver pickup event moves it to DELIVERING.
     */
    public void merchantMarkPreparing() {
        if (status != OrderStatus.ACCEPTED && status != OrderStatus.ASSIGNED) {
            throw invalidTransition("merchant mark preparing");
        }
        status = OrderStatus.PREPARING;
    }

    public boolean isAwaitingDriver() {
        return (status == OrderStatus.ACCEPTED || status == OrderStatus.PREPARING)
                && driverUserId == null && batchId == null;
    }

    /** Dispatch and kitchen progress are independent until pickup. */
    public void assignDriver(UUID driverUserId) {
        if (!isAwaitingDriver() || driverUserId == null) {
            throw invalidTransition("assign driver");
        }
        this.driverUserId = driverUserId;
        if (status == OrderStatus.ACCEPTED) status = OrderStatus.ASSIGNED;
    }

    /** Driver confirms the order assigned to them. The caller verifies it is the assigned driver. */
    public void deliveryAcceptAssignment() {
        if (status != OrderStatus.ASSIGNED && status != OrderStatus.PREPARING) {
            throw invalidTransition("delivery accept assignment");
        }
    }

    /** Reassignment must not reset kitchen progress or reopen customer cancellation. */
    public void releaseDriver() {
        if (status != OrderStatus.ASSIGNED && status != OrderStatus.PREPARING) {
            throw invalidTransition("release driver");
        }
        this.driverUserId = null;
        this.batchId = null;
        this.batchPickupIndex = null;
        this.batchDeliveryIndex = null;
        this.estimatedDeliveryAt = null;
        if (status == OrderStatus.ASSIGNED) status = OrderStatus.ACCEPTED;
    }

    /** Pickup: the driver leaves the restaurant, whether or not the merchant marked it as preparing. */
    public void deliveryStart() {
        if (status != OrderStatus.ASSIGNED && status != OrderStatus.PREPARING) {
            throw invalidTransition("delivery start");
        }
        status = OrderStatus.DELIVERING;
    }

    public void deliveryFinish(OrderStatus terminalStatus) {
        requireStatus(OrderStatus.DELIVERING, "delivery finish");
        if (terminalStatus != OrderStatus.SUCCESS && terminalStatus != OrderStatus.FAILED) {
            throw invalidTransition("delivery finish");
        }
        status = terminalStatus;
        if (terminalStatus == OrderStatus.SUCCESS) {
            completedAt = OffsetDateTime.now();
        }
    }

    public void adminTransitionTo(OrderStatus targetStatus) {
        if (!isValidAdminTransition(status, targetStatus)) {
            throw invalidTransition("admin transition");
        }
        status = targetStatus;
        if (targetStatus == OrderStatus.SUCCESS) {
            completedAt = OffsetDateTime.now();
        }
    }

    public String getDeliveryAddress() {
        return deliveryAddress;
    }

    public void setDeliveryAddress(String deliveryAddress) {
        this.deliveryAddress = deliveryAddress;
    }

    public BigDecimal getDeliveryLatitude() {
        return deliveryLatitude;
    }

    public void setDeliveryLatitude(BigDecimal deliveryLatitude) {
        this.deliveryLatitude = deliveryLatitude;
    }

    public BigDecimal getDeliveryLongitude() {
        return deliveryLongitude;
    }

    public void setDeliveryLongitude(BigDecimal deliveryLongitude) {
        this.deliveryLongitude = deliveryLongitude;
    }

    public String getCustomerNote() {
        return customerNote;
    }

    public void setCustomerNote(String customerNote) {
        this.customerNote = customerNote;
    }

    public BigDecimal getSubtotalAmount() {
        return subtotalAmount;
    }

    public void setSubtotalAmount(BigDecimal subtotalAmount) {
        this.subtotalAmount = subtotalAmount;
    }

    public BigDecimal getDeliveryFee() {
        return deliveryFee;
    }

    public void setDeliveryFee(BigDecimal deliveryFee) {
        this.deliveryFee = deliveryFee;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public void setPaymentStatus(PaymentStatus paymentStatus) {
        this.paymentStatus = paymentStatus;
    }

    public void markCodPaid() {
        if (paymentMethod != PaymentMethod.COD) {
            throw invalidPaymentTransition("mark COD paid");
        }
        if (paymentStatus == PaymentStatus.PAID) {
            return;
        }
        requirePaymentStatus(PaymentStatus.UNPAID, "mark COD paid");
        paymentStatus = PaymentStatus.PAID;
    }

    public void markCodFailed() {
        if (paymentMethod != PaymentMethod.COD) {
            throw invalidPaymentTransition("mark COD failed");
        }
        if (paymentStatus == PaymentStatus.FAILED) {
            return;
        }
        requirePaymentStatus(PaymentStatus.UNPAID, "mark COD failed");
        paymentStatus = PaymentStatus.FAILED;
    }

    /** Marks a VNPAY (online gateway) order as paid. Unlike {@link #markCodPaid()} this is allowed for non-COD orders. */
    public void markOnlinePaid() {
        if (paymentMethod == PaymentMethod.COD) {
            throw invalidPaymentTransition("mark online paid");
        }
        if (paymentStatus == PaymentStatus.PAID) {
            return;
        }
        requirePaymentStatus(PaymentStatus.UNPAID, "mark online paid");
        paymentStatus = PaymentStatus.PAID;
    }

    public void syncCodPaymentStatus(PaymentStatus targetPaymentStatus) {
        if (paymentMethod != PaymentMethod.COD) {
            return;
        }
        if (targetPaymentStatus == PaymentStatus.PAID) {
            markCodPaid();
        } else if (targetPaymentStatus == PaymentStatus.FAILED) {
            markCodFailed();
        }
    }

    /**
     * Marks a refunded order: the customer has been made whole, so the payment is no longer
     * outstanding. Only meaningful for orders that were actually paid.
     */
    public void markRefunded() {
        if (paymentStatus != PaymentStatus.PAID) {
            throw invalidPaymentTransition("mark refunded");
        }
        paymentStatus = PaymentStatus.REFUNDED;
    }

    public BigDecimal getCommissionAmount() {
        return commissionAmount;
    }

    public void setCommissionAmount(BigDecimal commissionAmount) {
        this.commissionAmount = commissionAmount;
    }

    public BigDecimal getShippingFeeMarginAmount() {
        return shippingFeeMarginAmount;
    }

    public void setShippingFeeMarginAmount(BigDecimal shippingFeeMarginAmount) {
        this.shippingFeeMarginAmount = shippingFeeMarginAmount;
    }

    public BigDecimal getPlatformProfitAmount() {
        return platformProfitAmount;
    }

    public void setPlatformProfitAmount(BigDecimal platformProfitAmount) {
        this.platformProfitAmount = platformProfitAmount;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
    }

    public OffsetDateTime getPlacedAt() {
        return placedAt;
    }

    public void setPlacedAt(OffsetDateTime placedAt) {
        this.placedAt = placedAt;
    }

    public OffsetDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(OffsetDateTime completedAt) {
        this.completedAt = completedAt;
    }

    /** JSON snapshot of the delivery-fee breakdown at order creation (null for legacy orders). */
    public String getFeeBreakdown() {
        return feeBreakdown;
    }

    public void setFeeBreakdown(String feeBreakdown) {
        this.feeBreakdown = feeBreakdown;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public void setBatchId(UUID batchId) {
        this.batchId = batchId;
    }

    public Integer getBatchPickupIndex() {
        return batchPickupIndex;
    }

    public void setBatchPickupIndex(Integer batchPickupIndex) {
        this.batchPickupIndex = batchPickupIndex;
    }

    public Integer getBatchDeliveryIndex() {
        return batchDeliveryIndex;
    }

    public void setBatchDeliveryIndex(Integer batchDeliveryIndex) {
        this.batchDeliveryIndex = batchDeliveryIndex;
    }

    public OffsetDateTime getEstimatedDeliveryAt() {
        return estimatedDeliveryAt;
    }

    public void setEstimatedDeliveryAt(OffsetDateTime estimatedDeliveryAt) {
        this.estimatedDeliveryAt = estimatedDeliveryAt;
    }

    private void requireStatus(OrderStatus expected, String action) {
        if (status != expected) {
            throw invalidTransition(action);
        }
    }

    private void requirePaymentStatus(PaymentStatus expected, String action) {
        if (paymentStatus != expected) {
            throw invalidPaymentTransition(action);
        }
    }

    private IllegalStateException invalidTransition(String action) {
        return new IllegalStateException("invalid transition for " + action + " from status " + status);
    }

    private IllegalStateException invalidPaymentTransition(String action) {
        return new IllegalStateException("invalid payment transition for " + action + " from status " + paymentStatus);
    }

    public static boolean isValidAdminTransition(OrderStatus current, OrderStatus target) {
        if (current == target) {
            return true;
        }

        return switch (current) {
            case PENDING -> target == OrderStatus.ACCEPTED || target == OrderStatus.CANCELLED || target == OrderStatus.FAILED;
            case ACCEPTED -> target == OrderStatus.ASSIGNED || target == OrderStatus.PREPARING
                    || target == OrderStatus.CANCELLED || target == OrderStatus.FAILED;
            case ASSIGNED -> target == OrderStatus.PREPARING
                    || target == OrderStatus.CANCELLED
                    || target == OrderStatus.FAILED;
            case PREPARING -> target == OrderStatus.DELIVERING || target == OrderStatus.CANCELLED || target == OrderStatus.FAILED;
            case DELIVERING -> target == OrderStatus.SUCCESS || target == OrderStatus.FAILED;
            case SUCCESS, CANCELLED, FAILED -> false;
        };
    }
}
