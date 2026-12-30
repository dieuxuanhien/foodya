package com.foodya.backend.infrastructure.repository;

import com.foodya.backend.domain.value_objects.PaymentTransactionStatus;
import com.foodya.backend.infrastructure.persistence.models.PaymentTransactionPersistenceModel;
import com.foodya.backend.infrastructure.persistence.models.OrderPersistenceModel;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransactionPersistenceModel, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderPersistenceModel o WHERE o.id = ?1")
    Optional<OrderPersistenceModel> lockOrder(UUID orderId);

    @Query("SELECT t.orderId FROM PaymentTransactionPersistenceModel t WHERE t.gatewayTxnRef = ?1 "
            + "AND t.gateway = com.foodya.backend.domain.value_objects.PaymentGateway.SEPAY")
    Optional<UUID> findSePayOrderId(String code);

    Optional<PaymentTransactionPersistenceModel> findByGatewayTxnRef(String gatewayTxnRef);

    Optional<PaymentTransactionPersistenceModel> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    List<PaymentTransactionPersistenceModel> findByStatusAndCreatedAtBefore(
            PaymentTransactionStatus status, OffsetDateTime before);

    Optional<PaymentTransactionPersistenceModel> findFirstByOrderIdAndStatusOrderByCreatedAtDesc(
            UUID orderId, PaymentTransactionStatus status);

    @org.springframework.data.jpa.repository.Query(
            "SELECT t FROM PaymentTransactionPersistenceModel t WHERE t.status = com.foodya.backend.domain.value_objects.PaymentTransactionStatus.COMPLETED "
                    + "AND EXISTS (SELECT 1 FROM OrderPersistenceModel o WHERE o.id = t.orderId "
                    + "AND o.status IN (com.foodya.backend.domain.value_objects.OrderStatus.CANCELLED, com.foodya.backend.domain.value_objects.OrderStatus.FAILED))")
    List<PaymentTransactionPersistenceModel> findCompletedForClosedOrders();
}
