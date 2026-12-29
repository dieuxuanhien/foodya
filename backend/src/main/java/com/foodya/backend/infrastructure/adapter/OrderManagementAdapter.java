package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.application.dto.BatchStopView;
import com.foodya.backend.application.dto.PaginatedResult;
import com.foodya.backend.application.ports.out.OrderManagementPort;
import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.entities.Order;
import com.foodya.backend.infrastructure.mapper.OrderMapper;
import com.foodya.backend.infrastructure.persistence.models.OrderPersistenceModel;
import com.foodya.backend.infrastructure.repository.OrderManagementRepository;
import com.foodya.backend.infrastructure.persistence.models.DriverOnlineSessionPersistenceModel;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Adapter: OrderManagementPort Implementation
 * 
 * Mediates between the application layer (OrderManagementPort) expecting
 * domain Order entities and the persistence layer (OrderManagementRepository)
 * working with OrderPersistenceModel.
 * 
 * Responsibility: Convert persistence models ↔ domain entities via OrderMapper.
 */
@Component
public class OrderManagementAdapter implements OrderManagementPort {

    private final OrderManagementRepository repository;
    private final OrderMapper mapper;
    private final EntityManager entityManager;

    public OrderManagementAdapter(OrderManagementRepository repository, OrderMapper mapper,
                                  EntityManager entityManager) {
        this.entityManager = entityManager;
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Optional<Order> findById(UUID orderId) {
        return repository.findById(Objects.requireNonNull(orderId))
                .map(mapper::toDomain);
    }

    @Override
    public PaginatedResult<Order> findByCustomerUserIdOrderByPlacedAtDesc(UUID customerUserId, int page, int size) {
        Page<OrderPersistenceModel> paged = repository.findByCustomerUserIdOrderByPlacedAtDesc(customerUserId, PageRequest.of(page, size));
        return new PaginatedResult<>(
                paged.getContent().stream().map(mapper::toDomain).toList(),
                paged.getNumber(),
                paged.getSize(),
                paged.getTotalElements(),
                paged.getTotalPages()
        );
    }

    @Override
    public PaginatedResult<Order> findByRestaurantIdOrderByPlacedAtDesc(UUID restaurantId, int page, int size) {
        Page<OrderPersistenceModel> paged = repository.findByRestaurantIdOrderByPlacedAtDesc(restaurantId, PageRequest.of(page, size));
        return new PaginatedResult<>(
                paged.getContent().stream().map(mapper::toDomain).toList(),
                paged.getNumber(),
                paged.getSize(),
                paged.getTotalElements(),
                paged.getTotalPages()
        );
    }

    @Override
    public List<Order> findByStatusInOrderByPlacedAtAsc(Collection<OrderStatus> statuses) {
        return repository.findByStatusInOrderByPlacedAtAsc(statuses)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public <T> T withAssignmentLocks(Collection<UUID> orderIds, UUID sessionId,
                                     Supplier<T> work) {
        // Matrix calculation and solving can take seconds. Refresh even with an open request session.
        orderIds.stream().distinct().sorted().forEach(id -> lockCurrent(OrderPersistenceModel.class, id));
        lockCurrent(DriverOnlineSessionPersistenceModel.class, sessionId);
        return work.get();
    }

    @Override
    @Transactional
    public <T> T withOrderLock(UUID orderId, Supplier<T> work) {
        lockCurrent(OrderPersistenceModel.class, orderId);
        return work.get();
    }

    private <T> void lockCurrent(Class<T> type, UUID id) {
        T row = entityManager.find(type, id);
        if (row == null || entityManager.getLockMode(row) == LockModeType.PESSIMISTIC_WRITE) return;
        // Do not discard earlier transitions when called within a larger transaction.
        entityManager.flush();
        entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public List<BatchStopView> findDriverStops(UUID batchId, UUID driverId) {
        return repository.findDriverStops(batchId, driverId);
    }

    @Override
    public List<Order> findEligibleForBatching() {
        return repository.findEligibleForBatching()
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findStaleByStatus(OrderStatus status, java.time.OffsetDateTime before) {
        return repository.findByStatusAndPlacedAtBeforeOrderByPlacedAtAsc(status, before)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findOpenByDriverUserId(UUID driverUserId) {
        return repository.findByDriverUserIdAndStatusInOrderByPlacedAtAsc(driverUserId, OPEN_FOR_DRIVER)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findCompletedByDriverUserId(UUID driverUserId,
                                                   java.time.OffsetDateTime from,
                                                   java.time.OffsetDateTime to) {
        return repository.findByDriverUserIdAndStatusAndCompletedAtBetweenOrderByCompletedAtAsc(
                        driverUserId, OrderStatus.SUCCESS, from, to)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    private static final List<OrderStatus> OPEN_FOR_DRIVER = List.of(
            OrderStatus.ASSIGNED, OrderStatus.PREPARING, OrderStatus.DELIVERING);

    @Override
    @SuppressWarnings("null")
    public Order save(Order order) {
        OrderPersistenceModel model = mapper.toPersistence(Objects.requireNonNull(order));
        OrderPersistenceModel saved = repository.save(model);
        return mapper.toDomain(saved);
    }
}
