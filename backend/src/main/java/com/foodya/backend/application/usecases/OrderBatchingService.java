package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.BatchStopView;
import com.foodya.backend.application.event.OrderNotificationEvent;
import com.foodya.backend.application.exception.ForbiddenException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.ports.in.DeliveryRouteUseCase;
import com.foodya.backend.application.ports.in.OrderBatchingUseCase;
import com.foodya.backend.application.ports.in.WalletUseCase;
import com.foodya.backend.application.ports.out.*;
import com.foodya.backend.domain.entities.*;
import com.foodya.backend.domain.value_objects.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Core orchestration service for order batching using VRPPD-TW.
 * Framework-free — no Spring annotations.
 */
public class OrderBatchingService implements OrderBatchingUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderBatchingService.class);

    private static final long DEFAULT_BATCH_COOLDOWN_SECONDS = 10;
    private static final long DEFAULT_MAX_WAIT_SECONDS = 120;
    private static final long DEFAULT_PICKUP_SERVICE_TIME = 300;   // 5 min
    private static final long DEFAULT_DELIVERY_SERVICE_TIME = 180; // 3 min
    private static final long DEFAULT_MAX_DELIVERY_TIME = 45 * 60; // 45 min
    private static final long DEFAULT_MAX_ROUTE_TIME = 90 * 60;    // 90 min
    private static final long DEFAULT_SOLVER_TIME_LIMIT = 3000;    // 3s
    private static final double DEFAULT_SEARCH_RADIUS_KM = 10.0;
    private static final int DEFAULT_MAX_BATCH_SIZE = 4;

    // Guards against overlapping batch cycles within a single JVM. @Scheduled
    // uses fixedDelay (serialized) so this is defense-in-depth; cross-instance
    // deployments still require a distributed lock.
    private final java.util.concurrent.locks.ReentrantLock cycleLock =
            new java.util.concurrent.locks.ReentrantLock();

    private final OrderManagementPort orderManagementPort;
    private final DriverOnlineSessionPort driverOnlineSessionPort;
    private final DistanceMatrixPort distanceMatrixPort;
    private final VrpSolverPort vrpSolverPort;
    private final OrderBatchPort orderBatchPort;
    private final GeoPort geoPort;
    private final OrderEventPublisherPort orderEventPublisherPort;
    private final SystemParameterPort systemParameterPort;
    private final DriverMatchingPort driverMatchingPort;
    private final RestaurantPort restaurantPort;
    private final DeliveryRouteUseCase deliveryRouteUseCase;
    private final OrderClosureService orderClosureService;
    private final WalletUseCase walletUseCase;

    public OrderBatchingService(OrderManagementPort orderManagementPort,
                                DriverOnlineSessionPort driverOnlineSessionPort,
                                DistanceMatrixPort distanceMatrixPort,
                                VrpSolverPort vrpSolverPort,
                                OrderBatchPort orderBatchPort,
                                GeoPort geoPort,
                                OrderEventPublisherPort orderEventPublisherPort,
                                SystemParameterPort systemParameterPort,
                                DriverMatchingPort driverMatchingPort,
                                RestaurantPort restaurantPort,
                                DeliveryRouteUseCase deliveryRouteUseCase,
                                OrderClosureService orderClosureService,
                                WalletUseCase walletUseCase) {
        this.orderManagementPort = orderManagementPort;
        this.driverOnlineSessionPort = driverOnlineSessionPort;
        this.distanceMatrixPort = distanceMatrixPort;
        this.vrpSolverPort = vrpSolverPort;
        this.orderBatchPort = orderBatchPort;
        this.geoPort = geoPort;
        this.orderEventPublisherPort = orderEventPublisherPort;
        this.systemParameterPort = systemParameterPort;
        this.driverMatchingPort = driverMatchingPort;
        this.restaurantPort = restaurantPort;
        this.deliveryRouteUseCase = deliveryRouteUseCase;
        this.orderClosureService = orderClosureService;
        this.walletUseCase = walletUseCase;
    }

    @Override
    public BatchCycleResult triggerBatchCycle() {
        if (!isBatchingEnabled()) {
            log.debug("Batching disabled, skipping cycle");
            return BatchCycleResult.empty();
        }
        if (!cycleLock.tryLock()) {
            log.warn("Batch cycle already running, skipping this tick");
            return BatchCycleResult.empty();
        }
        try {
            return runBatchCycle();
        } finally {
            cycleLock.unlock();
        }
    }

    private BatchCycleResult runBatchCycle() {
        // 1. Collect eligible orders
        List<Order> allAccepted = orderManagementPort
                .findEligibleForBatching();

        if (allAccepted.isEmpty()) {
            return BatchCycleResult.empty();
        }

        long cooldownSeconds = getConfigLong("batching.cooldown_seconds", DEFAULT_BATCH_COOLDOWN_SECONDS);
        long maxWaitSeconds = getConfigLong("batching.max_wait_for_batch_seconds", DEFAULT_MAX_WAIT_SECONDS);
        Instant now = Instant.now();

        // Separate urgent orders (waited too long) from batchable orders
        List<Order> urgentOrders = new ArrayList<>();
        List<Order> eligibleOrders = new ArrayList<>();

        for (Order order : allAccepted) {
            if (order.getPlacedAt() == null) continue;
            long waitedSeconds = Duration.between(order.getPlacedAt().toInstant(), now).getSeconds();
            if (waitedSeconds > maxWaitSeconds) {
                urgentOrders.add(order);
            } else if (waitedSeconds >= cooldownSeconds) {
                eligibleOrders.add(order);
            }
            // Orders within cooldown period are skipped — wait for next cycle
        }

        int singleAssigned = 0;

        // Urgent orders: immediate single assignment
        for (Order order : urgentOrders) {
            if (trySingleAssign(order)) {
                singleAssigned++;
            }
        }

        // If only 1 eligible order, single assign
        if (eligibleOrders.size() <= 1) {
            for (Order order : eligibleOrders) {
                if (trySingleAssign(order)) {
                    singleAssigned++;
                }
            }
            return new BatchCycleResult(0, 0, singleAssigned, 0, 0);
        }

        // 2. Collect available drivers — expand a k-ring around every eligible
        //    restaurant so drivers near (not just inside) the restaurant cell are found.
        double searchRadius = getConfigDouble("batching.search_radius_km", DEFAULT_SEARCH_RADIUS_KM);
        Map<UUID, LatLng> pickupsByRestaurant = new HashMap<>();
        for (Order order : eligibleOrders) {
            UUID id = order.getRestaurantId();
            if (!pickupsByRestaurant.containsKey(id)) {
                restaurantPort.findById(id).filter(r -> r.getLatitude() != null && r.getLongitude() != null)
                        .ifPresent(r -> pickupsByRestaurant.put(id, new LatLng(
                                r.getLatitude().doubleValue(), r.getLongitude().doubleValue())));
            }
        }
        eligibleOrders.removeIf(order -> !pickupsByRestaurant.containsKey(order.getRestaurantId())
                || order.getDeliveryLatitude() == null || order.getDeliveryLongitude() == null);
        if (eligibleOrders.size() <= 1) {
            if (!eligibleOrders.isEmpty() && trySingleAssign(eligibleOrders.getFirst())) singleAssigned++;
            return new BatchCycleResult(0, 0, singleAssigned, 0, 0);
        }
        Set<String> searchCells = new HashSet<>();
        for (LatLng point : pickupsByRestaurant.values()) {
            searchCells.addAll(geoPort.h3KRingRes9(point.lat(), point.lng(), searchRadius));
        }

        List<DriverOnlineSession> drivers = driverOnlineSessionPort
                .findOnlineDriversInH3Cells(searchCells)
                .stream()
                .filter(DriverOnlineSession::canAcceptOrder)
                .filter(s -> s.getCurrentLat() != null && s.getCurrentLng() != null)
                .toList();

        if (drivers.isEmpty()) {
            log.warn("No available drivers for {} eligible orders", eligibleOrders.size());
            for (Order order : eligibleOrders) {
                if (trySingleAssign(order)) singleAssigned++;
            }
            return new BatchCycleResult(0, 0, singleAssigned, 0, 0);
        }

        // Cap the problem size so the solver stays bounded: at most
        // max_batch_size orders per driver this cycle. Overflow is deferred to the
        // next cycle (or single-assigned once it becomes urgent).
        int maxBatchSize = Math.max(1, (int) getConfigLong("batching.max_batch_size", DEFAULT_MAX_BATCH_SIZE));
        int maxOrdersThisCycle = Math.max(maxBatchSize, maxBatchSize * drivers.size());
        List<Order> overflowOrders = new ArrayList<>();
        if (eligibleOrders.size() > maxOrdersThisCycle) {
            overflowOrders.addAll(eligibleOrders.subList(maxOrdersThisCycle, eligibleOrders.size()));
            eligibleOrders = new ArrayList<>(eligibleOrders.subList(0, maxOrdersThisCycle));
            log.info("Capping batch cycle to {} orders; {} deferred to next cycle",
                    maxOrdersThisCycle, overflowOrders.size());
        }

        // 3. Build location list and distance matrix
        List<LatLng> locations = new ArrayList<>();
        for (DriverOnlineSession driver : drivers) {
            locations.add(new LatLng(driver.getCurrentLat(), driver.getCurrentLng()));
        }
        for (Order order : eligibleOrders) {
            locations.add(pickupsByRestaurant.get(order.getRestaurantId()));
            locations.add(new LatLng(order.getDeliveryLatitude().doubleValue(),
                    order.getDeliveryLongitude().doubleValue()));
        }
        DistanceMatrixResult matrix;
        try {
            matrix = distanceMatrixPort.getFullMatrix(locations, "bike");
        } catch (Exception ex) {
            log.error("Distance matrix fetch failed, falling back to single assignment", ex);
            for (Order order : eligibleOrders) {
                if (trySingleAssign(order)) singleAssigned++;
            }
            return new BatchCycleResult(0, 0, singleAssigned, 0, 0);
        }

        // 4. Build VRP problem
        VrpProblem problem = buildVrpProblem(matrix, eligibleOrders, drivers, maxBatchSize);

        // 5. Solve
        Optional<VrpSolution> solution;
        try {
            solution = vrpSolverPort.solve(problem);
        } catch (Exception ex) {
            log.error("VRP solver failed, falling back to single assignment", ex);
            for (Order order : eligibleOrders) {
                if (trySingleAssign(order)) singleAssigned++;
            }
            return new BatchCycleResult(0, 0, singleAssigned, 0, 0);
        }

        if (solution.isEmpty()) {
            log.warn("VRP solver returned no solution, falling back to single assignment");
            for (Order order : eligibleOrders) {
                if (trySingleAssign(order)) singleAssigned++;
            }
            return new BatchCycleResult(0, 0, singleAssigned, 0, 0);
        }

        // 6. Persist batches and notify
        VrpSolution sol = solution.get();
        int batchesCreated = 0;
        int ordersAssigned = 0;
        Set<UUID> assignedOrderIds = new HashSet<>();

        Map<UUID, VrpOrder> candidates = problem.orders().stream()
                .collect(Collectors.toMap(VrpOrder::orderId, order -> order));
        for (VrpRoute route : sol.routes()) {
            if (!validRoute(route, candidates, assignedOrderIds)) continue;
            // A route with just one pair is a single delivery. Preserve the solver's driver
            // without creating a batch that would block their next multi-order route.
            if (route.stops().size() == 2) {
                UUID id = route.stops().getFirst().orderId();
                if (assignSingle(id, route.driverUserId(), route.sessionId())) {
                    assignedOrderIds.add(id);
                    singleAssigned++;
                }
                continue;
            }
            List<VrpRouteStop> stops = route.stops().stream().map(stop -> {
                LatLng point = locations.get(stop.nodeIndex());
                return new VrpRouteStop(stop.orderId(), stop.type(), stop.nodeIndex(), point.lat(), point.lng(),
                        stop.estimatedArrivalSeconds(), stop.serviceDurationSeconds());
            }).toList();
            List<UUID> ids = stops.stream().map(VrpRouteStop::orderId).distinct().toList();
            List<Order> saved = orderManagementPort.withAssignmentLocks(ids, route.sessionId(),
                    () -> commitRoute(route, stops, ids, sol, maxBatchSize));
            if (saved.isEmpty()) continue;

            UUID batchId = saved.getFirst().getBatchId();
            for (Order order : saved) {
                assignedOrderIds.add(order.getId());
                publishOrderEvent(order, "ORDER_ASSIGNED", "Order " + order.getOrderCode() + " assigned to batch");
            }
            generateRouteSafely("batch " + batchId, () ->
                    deliveryRouteUseCase.planBatchRoute(batchId, route.driverUserId(),
                            stops.stream().map(stop -> new RouteWaypoint(stop.lat(), stop.lng(),
                                    stop.type() == VrpRouteStop.StopType.PICKUP
                                            ? RouteWaypoint.PICKUP : RouteWaypoint.DROPOFF,
                                    stop.orderId())).toList()));
            ordersAssigned += saved.size();
            batchesCreated++;
        }

        // 7. Fallback: orders not assigned by solver → single assign.
        // Try individual dispatch for orders left out of the persisted routes.
        int droppedOrders = 0;
        for (Order order : eligibleOrders) {
            if (!assignedOrderIds.contains(order.getId())) {
                droppedOrders++;
                if (trySingleAssign(order)) {
                    singleAssigned++;
                }
            }
        }

        // Leave overflow orders in the pool so
        // the next cycle batches them (they become urgent and single-assign if the
        // queue keeps growing).
        if (!overflowOrders.isEmpty()) {
            log.debug("{} orders deferred to next batch cycle", overflowOrders.size());
        }

        return new BatchCycleResult(batchesCreated, ordersAssigned, singleAssigned,
                droppedOrders, sol.solverTimeMs());
    }

    @Override
    public OrderBatch getActiveBatchForDriver(UUID driverUserId) {
        return orderBatchPort.findActiveBatchForDriver(driverUserId)
                .orElseThrow(() -> new NotFoundException("No active batch found for driver"));
    }

    @Override
    public OrderBatch getBatchDetail(UUID batchId) {
        return orderBatchPort.findById(batchId)
                .orElseThrow(() -> new NotFoundException("Batch not found"));
    }

    @Override
    public List<BatchOrderItem> getBatchItems(UUID batchId) {
        return orderBatchPort.findBatchItemsByBatchId(batchId);
    }

    @Override
    public List<BatchStopView> getDriverStops(UUID batchId, UUID driverId) {
        return orderManagementPort.findDriverStops(batchId, driverId);
    }

    @Override
    public BatchOrderItem markPickupComplete(UUID batchId, UUID orderId, UUID driverUserId) {
        return orderManagementPort.withOrderLock(orderId,
                () -> markPickupCompleteLocked(batchId, orderId, driverUserId));
    }

    private BatchOrderItem markPickupCompleteLocked(UUID batchId, UUID orderId, UUID driverUserId) {
        Order order = requireAssignedBatchOrder(batchId, orderId, driverUserId);

        BatchOrderItem item = orderBatchPort.findBatchItemByBatchIdAndOrderId(batchId, orderId)
                .orElseThrow(() -> new NotFoundException("Order not found in batch"));
        try {
            item.markPickedUp();
        } catch (IllegalStateException ex) {
            throw new ValidationException("order cannot be picked up in its current state",
                    Map.of("itemStatus", item.getItemStatus().name()));
        }
        if (order.getStatus() != OrderStatus.ASSIGNED && order.getStatus() != OrderStatus.PREPARING) {
            throw new ValidationException("order cannot be picked up", Map.of("status", order.getStatus().name()));
        }
        walletUseCase.fundCodPickup(orderId, driverUserId);

        OrderBatch batch = getBatchDetail(batchId);
        if (batch.getStatus() == BatchStatus.PENDING) {
            batch.activate();
            orderBatchPort.save(batch);
        }
        orderBatchPort.saveBatchItem(item);

        order.deliveryStart();
        orderManagementPort.save(order);
        publishOrderEvent(order, "ORDER_DELIVERING",
                "Order " + order.getOrderCode() + " picked up and out for delivery");
        return item;
    }

    @Override
    public BatchOrderItem markDeliveryComplete(UUID batchId, UUID orderId, UUID driverUserId) {
        return orderManagementPort.withOrderLock(orderId,
                () -> markDeliveryCompleteLocked(batchId, orderId, driverUserId));
    }

    private BatchOrderItem markDeliveryCompleteLocked(UUID batchId, UUID orderId, UUID driverUserId) {
        Order order = requireAssignedBatchOrder(batchId, orderId, driverUserId);
        BatchOrderItem item = orderBatchPort.findBatchItemByBatchIdAndOrderId(batchId, orderId)
                .orElseThrow(() -> new NotFoundException("Order not found in batch"));
        try {
            item.markDelivered();
        } catch (IllegalStateException ex) {
            throw new ValidationException("order cannot be delivered in its current state",
                    Map.of("itemStatus", item.getItemStatus().name()));
        }
        if (order.getStatus() != OrderStatus.DELIVERING) {
            throw new ValidationException("confirm pickup before delivery", Map.of("status", "must be DELIVERING"));
        }
        order.deliveryFinish(OrderStatus.SUCCESS);
        orderClosureService.settleCodPayment(order, OrderStatus.SUCCESS);
        orderManagementPort.save(order);
        orderBatchPort.saveBatchItem(item);
        publishOrderEvent(order, "ORDER_SUCCESS", "Order " + order.getOrderCode() + " delivered");
        orderClosureService.onDelivered(driverUserId, orderId);
        orderBatchPort.refreshBatchStatus(batchId);
        return item;
    }

    @Override
    public BatchOrderItem markDeliveryFailed(UUID batchId, UUID orderId, UUID driverUserId, String reason) {
        return orderManagementPort.withOrderLock(orderId,
                () -> markDeliveryFailedLocked(batchId, orderId, driverUserId, reason));
    }

    private BatchOrderItem markDeliveryFailedLocked(UUID batchId, UUID orderId, UUID driverUserId, String reason) {
        Order order = requireAssignedBatchOrder(batchId, orderId, driverUserId);
        orderBatchPort.findBatchItemByBatchIdAndOrderId(batchId, orderId)
                .orElseThrow(() -> new NotFoundException("Order not found in batch"));
        if (order.getStatus() != OrderStatus.DELIVERING) {
            throw new ValidationException("only a picked-up order can be marked as failed",
                    Map.of("status", "must be DELIVERING; reject the order instead before pickup"));
        }

        order.deliveryFinish(OrderStatus.FAILED);
        order.setCancelReason(reason);
        orderClosureService.settleCodPayment(order, OrderStatus.FAILED);
        Order saved = orderManagementPort.save(order);
        orderClosureService.onClosed(saved, batchId, driverUserId, "driver", reason);
        publishOrderEvent(saved, "ORDER_FAILED",
                "Order " + saved.getOrderCode() + " could not be delivered: " + reason);
        return orderBatchPort.findBatchItemByBatchIdAndOrderId(batchId, orderId)
                .orElseThrow(() -> new NotFoundException("Order not found in batch"));
    }

    private Order requireAssignedBatchOrder(UUID batchId, UUID orderId, UUID driverUserId) {
        Order order = orderManagementPort.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        if (!batchId.equals(order.getBatchId()) || !driverUserId.equals(order.getDriverUserId())
                || !driverUserId.equals(getBatchDetail(batchId).getDriverUserId())) {
            throw new ForbiddenException("Order is not assigned to this driver and batch");
        }
        return order;
    }

    @Override
    public CustomerBatchInfo getCustomerBatchInfo(UUID orderId, UUID customerUserId) {
        Order order = orderManagementPort.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        if (!order.getCustomerUserId().equals(customerUserId)) {
            throw new ForbiddenException("Order does not belong to customer");
        }
        if (order.getBatchId() == null) {
            throw new NotFoundException("Order is not part of a batch");
        }

        OrderBatch batch = getBatchDetail(order.getBatchId());
        List<BatchOrderItem> items = orderBatchPort.findBatchItemsByBatchId(batch.getId());

        BatchOrderItem myItem = items.stream()
                .filter(i -> i.getOrderId().equals(orderId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Order not found in batch"));

        int totalOrders = items.size();
        int myPosition = myItem.getDeliveryIndex() + 1;
        Instant estimatedAt = myItem.getEstimatedDeliveryAt();
        int minutesRemaining = estimatedAt != null
                ? (int) Math.max(0, Duration.between(Instant.now(), estimatedAt).toMinutes())
                : 0;

        return new CustomerBatchInfo(batch.getId(), totalOrders, myPosition,
                estimatedAt, minutesRemaining);
    }

    @Override
    public List<OrderBatch> getAllBatches() {
        return orderBatchPort.findAllOrderByCreatedAtDesc();
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private boolean isBatchingEnabled() {
        return systemParameterPort.findById("batching.enabled")
                .map(p -> "true".equalsIgnoreCase(p.getValue()))
                .orElse(true);
    }

    private long getConfigLong(String key, long defaultValue) {
        return systemParameterPort.findById(key)
                .map(p -> {
                    try { return Long.parseLong(p.getValue()); }
                    catch (NumberFormatException e) { return defaultValue; }
                })
                .orElse(defaultValue);
    }

    private double getConfigDouble(String key, double defaultValue) {
        return systemParameterPort.findById(key)
                .map(p -> {
                    try { return Double.parseDouble(p.getValue()); }
                    catch (NumberFormatException e) { return defaultValue; }
                })
                .orElse(defaultValue);
    }

    private boolean validRoute(VrpRoute route, Map<UUID, VrpOrder> candidates, Set<UUID> assigned) {
        Set<UUID> pickups = new HashSet<>();
        Set<UUID> deliveries = new HashSet<>();
        for (VrpRouteStop stop : route.stops()) {
            UUID id = stop.orderId();
            VrpOrder order = candidates.get(id);
            if (order == null || assigned.contains(id)) return false;
            if (stop.type() == VrpRouteStop.StopType.PICKUP) {
                if (stop.nodeIndex() != order.pickupNodeIndex() || !pickups.add(id)) return false;
            } else if (stop.nodeIndex() != order.deliveryNodeIndex()
                    || !pickups.contains(id) || !deliveries.add(id)) return false;
        }
        return !pickups.isEmpty() && pickups.equals(deliveries);
    }

    private List<Order> commitRoute(VrpRoute route, List<VrpRouteStop> stops, List<UUID> ids,
                                    VrpSolution solution, int maxBatchSize) {
        DriverOnlineSession session = availableSession(route.driverUserId(), route.sessionId(), ids.size());
        if (session == null || ids.size() > maxBatchSize ||
                orderBatchPort.findActiveBatchForDriver(route.driverUserId()).isPresent()) return List.of();

        List<Order> orders = new ArrayList<>();
        for (UUID id : ids) {
            Order order = orderManagementPort.findById(id).orElse(null);
            if (order == null || !order.isAwaitingDriver()) return List.of();
            orders.add(order);
        }

        List<VrpRouteStop> pickups = stops.stream()
                .filter(stop -> stop.type() == VrpRouteStop.StopType.PICKUP).toList();
        List<VrpRouteStop> deliveries = stops.stream()
                .filter(stop -> stop.type() == VrpRouteStop.StopType.DELIVERY).toList();
        String metadata = String.format(Locale.ROOT,
                "{\"solver_time_ms\":%d,\"objective_value\":%d,\"num_orders\":%d}",
                solution.solverTimeMs(), solution.objectiveValue(), ids.size());
        OrderBatch batch = orderBatchPort.save(OrderBatch.create(route.driverUserId(), route.sessionId(),
                buildSequenceJson(stops, VrpRouteStop.StopType.PICKUP),
                buildSequenceJson(stops, VrpRouteStop.StopType.DELIVERY),
                Math.toIntExact(route.routeDistanceMeters()), Math.toIntExact(route.routeDurationSeconds()), metadata));

        Map<UUID, Integer> deliveryIndex = new HashMap<>();
        for (int i = 0; i < deliveries.size(); i++) deliveryIndex.put(deliveries.get(i).orderId(), i);
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            int drop = deliveryIndex.get(order.getId());
            Instant pickupAt = batch.getCreatedAt().plusSeconds(pickups.get(i).estimatedArrivalSeconds());
            Instant deliveryAt = batch.getCreatedAt().plusSeconds(deliveries.get(drop).estimatedArrivalSeconds());
            order.assignDriver(route.driverUserId());
            order.setBatchId(batch.getId());
            order.setBatchPickupIndex(i);
            order.setBatchDeliveryIndex(drop);
            order.setEstimatedDeliveryAt(deliveryAt.atOffset(java.time.ZoneOffset.UTC));
            orderManagementPort.save(order);
            orderBatchPort.saveBatchItem(BatchOrderItem.create(batch.getId(), order.getId(),
                    i, drop, pickupAt, deliveryAt));
            session.startDelivery();
        }
        driverOnlineSessionPort.save(session);
        return orders;
    }

    private DriverOnlineSession availableSession(UUID driver, UUID sessionId, int count) {
        return driverOnlineSessionPort.findActiveSession(driver)
                .filter(s -> sessionId.equals(s.getId()) && s.canAcceptOrder())
                .filter(s -> s.getMaxConcurrentOrders() - s.getActiveOrderCount() >= count)
                .orElse(null);
    }

    private boolean trySingleAssign(Order order) {
        try {
            Restaurant restaurant = restaurantPort.findById(order.getRestaurantId()).orElse(null);
            if (restaurant == null || restaurant.getLatitude() == null || restaurant.getLongitude() == null
                    || order.getDeliveryLatitude() == null || order.getDeliveryLongitude() == null) return false;

            DriverMatchRequest req = new DriverMatchRequest(
                    restaurant.getLatitude().doubleValue(),
                    restaurant.getLongitude().doubleValue(),
                    order.getDeliveryLatitude().doubleValue(),
                    order.getDeliveryLongitude().doubleValue(),
                    order.getTotalAmount());

            Optional<DriverMatchResult> match = driverMatchingPort.findBestDriver(req);
            if (match.isEmpty()) return false;

            return assignSingle(order.getId(), match.get().driverUserId(), match.get().sessionId());
        } catch (Exception ex) {
            log.error("Single assign failed for order {}", order.getOrderCode(), ex);
            return false;
        }
    }

    private boolean assignSingle(UUID orderId, UUID driverId, UUID sessionId) {
        Order saved = orderManagementPort.withAssignmentLocks(List.of(orderId), sessionId, () -> {
            Order current = orderManagementPort.findById(orderId).orElse(null);
            DriverOnlineSession session = availableSession(driverId, sessionId, 1);
            if (current == null || !current.isAwaitingDriver() || session == null) return null;
            current.assignDriver(driverId);
            session.startDelivery();
            driverOnlineSessionPort.save(session);
            return orderManagementPort.save(current);
        });
        if (saved == null) return false;
        generateRouteSafely(saved.getOrderCode(), () ->
                deliveryRouteUseCase.planOrderRoute(saved.getId(), driverId));
        publishOrderEvent(saved, "ORDER_ASSIGNED", "Driver assigned to order " + saved.getOrderCode());
        return true;
    }

    /** Route planning must never break the assignment that already happened. */
    private void generateRouteSafely(String subject, java.util.function.Supplier<?> routeGeneration) {
        try {
            routeGeneration.get();
        } catch (Exception ex) {
            log.error("Route calculation failed for {}", subject, ex);
        }
    }

    private VrpProblem buildVrpProblem(DistanceMatrixResult matrix, List<Order> orders,
                                        List<DriverOnlineSession> drivers, int maxBatchSize) {
        int numDrivers = drivers.size();
        long pickupServiceTime = getConfigLong("batching.pickup_service_time_seconds", DEFAULT_PICKUP_SERVICE_TIME);
        long deliveryServiceTime = getConfigLong("batching.delivery_service_time_seconds", DEFAULT_DELIVERY_SERVICE_TIME);
        long maxDeliveryTime = getConfigLong("batching.max_delivery_time_minutes", DEFAULT_MAX_DELIVERY_TIME / 60) * 60;
        long maxRouteTime = DEFAULT_MAX_ROUTE_TIME;
        long solverTimeLimit = getConfigLong("batching.solver_time_limit_ms", DEFAULT_SOLVER_TIME_LIMIT);

        List<VrpOrder> vrpOrders = new ArrayList<>();
        Map<Integer, long[]> timeWindows = new HashMap<>();
        Map<Integer, Long> serviceTimes = new HashMap<>();

        // Driver depot nodes: indices 0..numDrivers-1
        for (int i = 0; i < numDrivers; i++) {
            timeWindows.put(i, new long[]{0, maxRouteTime});
            serviceTimes.put(i, 0L);
        }

        // Order nodes: for order i, pickup = numDrivers + 2*i, delivery = numDrivers + 2*i + 1
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            int pickupIdx = numDrivers + 2 * i;
            int deliveryIdx = numDrivers + 2 * i + 1;

            long twEnd = maxDeliveryTime; // relative from route start

            vrpOrders.add(new VrpOrder(
                    order.getId(), pickupIdx, deliveryIdx,
                    0, twEnd,
                    pickupServiceTime, deliveryServiceTime));

            timeWindows.put(pickupIdx, new long[]{0, twEnd});
            timeWindows.put(deliveryIdx, new long[]{0, twEnd});
            serviceTimes.put(pickupIdx, pickupServiceTime);
            serviceTimes.put(deliveryIdx, deliveryServiceTime);
        }

        List<VrpDriver> vrpDrivers = new ArrayList<>();
        for (int i = 0; i < numDrivers; i++) {
            DriverOnlineSession d = drivers.get(i);
            vrpDrivers.add(new VrpDriver(
                    d.getDriverUserId(), d.getId(),
                    i,
                    Math.min(maxBatchSize, d.getMaxConcurrentOrders() - d.getActiveOrderCount())));
        }

        return new VrpProblem(
                matrix.timeMatrix(), matrix.distanceMatrix(),
                vrpOrders, vrpDrivers,
                timeWindows, serviceTimes,
                maxRouteTime, solverTimeLimit);
    }

    private String buildSequenceJson(List<VrpRouteStop> stops, VrpRouteStop.StopType type) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < stops.size(); i++) {
            VrpRouteStop stop = stops.get(i);
            if (stop.type() != type) continue;
            if (sb.length() > 1) sb.append(",");
            sb.append(String.format(Locale.ROOT,
                    "{\"orderId\":\"%s\",\"routeIndex\":%d,\"lat\":%.7f,\"lng\":%.7f,\"estimatedArrivalSec\":%d,\"serviceTimeSec\":%d}",
                    stop.orderId(), i, stop.lat(), stop.lng(),
                    stop.estimatedArrivalSeconds(), stop.serviceDurationSeconds()));
        }
        sb.append("]");
        return sb.toString();
    }

    private void publishOrderEvent(Order order, String eventType, String message) {
        try {
            Restaurant restaurant = restaurantPort.findById(order.getRestaurantId()).orElse(null);
            UUID merchantUserId = restaurant != null ? restaurant.getOwnerUserId() : null;
            orderEventPublisherPort.publishOrderNotification(new OrderNotificationEvent(
                    order.getId(), order.getOrderCode(),
                    order.getCustomerUserId(), merchantUserId, order.getDriverUserId(),
                    order.getStatus(), eventType,
                    "Order update " + order.getOrderCode(), message));
        } catch (Exception ex) {
            log.warn("Failed to publish order event for {}: {}", order.getOrderCode(), ex.getMessage());
        }
    }
}
