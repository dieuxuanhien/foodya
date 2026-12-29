package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.dto.PaginatedResult;
import com.foodya.backend.application.dto.OrderData;
import com.foodya.backend.application.dto.MenuCategoryData;
import com.foodya.backend.application.dto.RestaurantData;
import com.foodya.backend.application.dto.MenuItemData;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.in.AdminGovernanceUseCase;
import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import com.foodya.backend.interfaces.rest.dto.ApiSuccessResponse;
import com.foodya.backend.interfaces.rest.dto.CreateMenuItemApiRequest;
import com.foodya.backend.interfaces.rest.dto.OrderDetailResponse;
import com.foodya.backend.interfaces.rest.dto.OrderStatusUpdateApiRequest;
import com.foodya.backend.interfaces.rest.dto.AdminOrderSummaryResponse;
import com.foodya.backend.interfaces.rest.dto.PageMetadata;
import com.foodya.backend.interfaces.rest.dto.MenuCategoryResponse;
import com.foodya.backend.interfaces.rest.dto.AdminRestaurantResponse;
import com.foodya.backend.interfaces.rest.dto.MenuItemResponse;
import com.foodya.backend.interfaces.rest.dto.UpdateMenuItemApiRequest;
import com.foodya.backend.interfaces.rest.mapper.CommonApiMapper;
import com.foodya.backend.interfaces.rest.support.CurrentUser;
import com.foodya.backend.interfaces.rest.support.RequestTrace;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin Governance", description = "Admin oversight of restaurants, orders and menu items")
@Validated
public class AdminGovernanceController {

    private final AdminGovernanceUseCase adminGovernanceService;

    public AdminGovernanceController(AdminGovernanceUseCase adminGovernanceService) {
        this.adminGovernanceService = adminGovernanceService;
    }

    @Operation(summary = "List all restaurants", description = "Admin listing of restaurants across all merchants, filterable by keyword.")
    @GetMapping("/restaurants")
    public ResponseEntity<ApiSuccessResponse<List<AdminRestaurantResponse>>> listRestaurants(@RequestParam(required = false) String q,
                                                                                                @RequestParam(required = false) String status,
                                                                                                @RequestParam(required = false) @Min(0) Integer page,
                                                                                                @RequestParam(required = false) @Min(1) @Max(1000) Integer size,
                                                                                                HttpServletRequest request) {
        RestaurantStatus restaurantStatus = parseRestaurantStatus(status);
        PaginatedResult<RestaurantData> result = adminGovernanceService.listRestaurants(q, restaurantStatus, page, size);

        List<AdminRestaurantResponse> data = result.items().stream()
                .map(AdminRestaurantResponse::from)
                .toList();

        return ResponseEntity.ok(ApiSuccessResponse.of(
                data,
                new PageMetadata(result.page(), result.size(), result.totalElements(), result.totalPages()),
                RequestTrace.from(request)
        ));
    }

    @Operation(summary = "Get restaurant detail", description = "Full admin view of one restaurant.")
    @GetMapping("/restaurants/{id}")
    public ResponseEntity<ApiSuccessResponse<AdminRestaurantResponse>> getRestaurantById(@PathVariable String id, HttpServletRequest request) {
        RestaurantData restaurant = adminGovernanceService.getRestaurantById(parseUuid(id, "id"));
        return ResponseEntity.ok(ApiSuccessResponse.of(AdminRestaurantResponse.from(restaurant), RequestTrace.from(request)));
    }

    @Operation(summary = "Create restaurant", description = "Admin creates a restaurant on behalf of a merchant.")
    @PostMapping("/restaurants")
    public ResponseEntity<ApiSuccessResponse<AdminRestaurantResponse>> createRestaurant(Authentication authentication,
                                                                                         @Valid @RequestBody com.foodya.backend.interfaces.rest.dto.AdminRestaurantCreateRequest req,
                                                                                         HttpServletRequest request) {
        var command = new com.foodya.backend.application.dto.AdminRestaurantCreateCommand(
                req.ownerUserId(), req.name(), req.description(), req.addressLine(), req.cuisineType(),
                req.isOpen(), req.status(), req.latitude(), req.longitude(), req.maxDeliveryKm()
        );
        RestaurantData restaurant = adminGovernanceService.createRestaurant(command, CurrentUser.userId(authentication));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiSuccessResponse.of(AdminRestaurantResponse.from(restaurant), RequestTrace.from(request)));
    }

    @Operation(summary = "Update restaurant", description = "Admin edit of restaurant profile fields.")
    @PutMapping("/restaurants/{id}")
    public ResponseEntity<ApiSuccessResponse<AdminRestaurantResponse>> updateRestaurant(Authentication authentication,
                                                                                         @PathVariable String id,
                                                                                         @Valid @RequestBody com.foodya.backend.interfaces.rest.dto.AdminRestaurantUpdateRequest req,
                                                                                         HttpServletRequest request) {
        var command = new com.foodya.backend.application.dto.AdminRestaurantUpdateCommand(
                req.ownerUserId(), req.name(), req.description(), req.addressLine(), req.cuisineType(),
                req.isOpen(), req.status(), req.latitude(), req.longitude(), req.maxDeliveryKm()
        );
        RestaurantData restaurant = adminGovernanceService.updateRestaurant(parseUuid(id, "id"), command, CurrentUser.userId(authentication));
        return ResponseEntity.ok(ApiSuccessResponse.of(AdminRestaurantResponse.from(restaurant), RequestTrace.from(request)));
    }

    @Operation(summary = "Approve restaurant", description = "Sets the restaurant status to ACTIVE, which makes it visible in the public catalog. Allowed from any current status.")
    @PostMapping("/restaurants/{id}/approve")
    public ResponseEntity<ApiSuccessResponse<AdminRestaurantResponse>> approveRestaurant(Authentication authentication,
                                                                                            @PathVariable String id,
                                                                                            HttpServletRequest request) {
        RestaurantData restaurant = adminGovernanceService.approveRestaurant(parseUuid(id, "id"), CurrentUser.userId(authentication));
        return ResponseEntity.ok(ApiSuccessResponse.of(AdminRestaurantResponse.from(restaurant), RequestTrace.from(request)));
    }

    @Operation(summary = "Reject restaurant", description = "Moves a PENDING restaurant to REJECTED.")
    @PostMapping("/restaurants/{id}/reject")
    public ResponseEntity<ApiSuccessResponse<AdminRestaurantResponse>> rejectRestaurant(Authentication authentication,
                                                                                            @PathVariable String id,
                                                                                            HttpServletRequest request) {
        RestaurantData restaurant = adminGovernanceService.rejectRestaurant(parseUuid(id, "id"), CurrentUser.userId(authentication));
        return ResponseEntity.ok(ApiSuccessResponse.of(AdminRestaurantResponse.from(restaurant), RequestTrace.from(request)));
    }

    @Operation(summary = "Delete restaurant", description = "Permanently deletes the restaurant. Blocked with 409 while it has orders in progress.")
    @DeleteMapping("/restaurants/{id}")
    public ResponseEntity<Void> deleteRestaurant(Authentication authentication, @PathVariable String id) {
        adminGovernanceService.deleteRestaurant(parseUuid(id, "id"), CurrentUser.userId(authentication));
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "List all orders", description = "Admin listing of orders, filterable by status and restaurant.")
    @GetMapping("/orders")
    public ResponseEntity<ApiSuccessResponse<List<AdminOrderSummaryResponse>>> listOrders(@RequestParam(required = false) String status,
                                                                                      @RequestParam(required = false) @Min(0) Integer page,
                                                                                      @RequestParam(required = false) @Min(1) @Max(1000) Integer size,
                                                                                      HttpServletRequest request) {
        OrderStatus orderStatus = parseOrderStatus(status);
        PaginatedResult<OrderData> result = adminGovernanceService.listOrders(orderStatus, page, size);

        List<AdminOrderSummaryResponse> data = result.items().stream()
                .map(this::toOrderSummary)
                .toList();

        return ResponseEntity.ok(ApiSuccessResponse.of(
                data,
                new PageMetadata(result.page(), result.size(), result.totalElements(), result.totalPages()),
                RequestTrace.from(request)
        ));
    }

    @Operation(summary = "List restaurant menu categories", description = "Admin read of a restaurant's menu categories.")
    @GetMapping("/restaurants/{id}/menu-categories")
    public ResponseEntity<ApiSuccessResponse<List<MenuCategoryResponse>>> listMenuCategories(@PathVariable String id,
                                                                                            @RequestParam(required = false) @Min(0) Integer page,
                                                                                            @RequestParam(required = false) @Min(1) @Max(1000) Integer size,
                                                                                            HttpServletRequest request) {
        PaginatedResult<MenuCategoryData> result = adminGovernanceService.listMenuCategories(parseUuid(id, "id"), page, size);
        List<MenuCategoryResponse> data = result.items().stream()
                .map(CommonApiMapper::toMenuCategoryResponse)
                .toList();

        return ResponseEntity.ok(ApiSuccessResponse.of(
                data,
                new PageMetadata(result.page(), result.size(), result.totalElements(), result.totalPages()),
                RequestTrace.from(request)
        ));
    }

    @Operation(summary = "List menu items", description = "Admin listing of menu items, filterable by restaurant.")
    @GetMapping("/menu-items")
    public ResponseEntity<ApiSuccessResponse<List<MenuItemResponse>>> listMenuItems(@RequestParam(required = false) String restaurantId,
                                                                                    @RequestParam(required = false) String categoryCode,
                                                                                    @RequestParam(required = false) String q,
                                                                                    @RequestParam(required = false) @Min(0) Integer page,
                                                                                    @RequestParam(required = false) @Min(1) @Max(1000) Integer size,
                                                                                    HttpServletRequest request) {
        UUID restaurantUuid = parseNullableUuid(restaurantId, "restaurantId");
        PaginatedResult<MenuItemData> result = adminGovernanceService.listMenuItems(restaurantUuid, categoryCode, q, page, size);

        List<MenuItemResponse> data = result.items().stream()
                .map(CommonApiMapper::toMenuItemResponse)
                .toList();

        return ResponseEntity.ok(ApiSuccessResponse.of(
                data,
                new PageMetadata(result.page(), result.size(), result.totalElements(), result.totalPages()),
                RequestTrace.from(request)
        ));
    }

    @Operation(summary = "Create menu item", description = "Admin creates a menu item under a restaurant.")
    @PostMapping("/restaurants/{id}/menu-items")
    public ResponseEntity<ApiSuccessResponse<MenuItemResponse>> createMenuItem(Authentication authentication,
                                                                               @PathVariable String id,
                                                                               @Valid @RequestBody CreateMenuItemApiRequest req,
                                                                               HttpServletRequest request) {
        MenuItemData menuItem = adminGovernanceService.createMenuItem(parseUuid(id, "id"), req.toApplicationDto(), CurrentUser.userId(authentication));
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED).body(ApiSuccessResponse.of(CommonApiMapper.toMenuItemResponse(menuItem), RequestTrace.from(request)));
    }

    @Operation(summary = "Update menu item", description = "Admin edit of a menu item.")
    @PutMapping("/menu-items/{id}")
    public ResponseEntity<ApiSuccessResponse<MenuItemResponse>> updateMenuItem(Authentication authentication,
                                                                               @PathVariable String id,
                                                                               @Valid @RequestBody UpdateMenuItemApiRequest req,
                                                                               HttpServletRequest request) {
        MenuItemData menuItem = adminGovernanceService.updateMenuItem(parseUuid(id, "id"), req.toApplicationDto(), CurrentUser.userId(authentication));
        return ResponseEntity.ok(ApiSuccessResponse.of(CommonApiMapper.toMenuItemResponse(menuItem), RequestTrace.from(request)));
    }

    @Operation(summary = "Override order status", description = "Sets an order status along the allowed transition model (not arbitrary). A paid order moved to CANCELLED or FAILED is refunded, and a cancelled order releases its driver.")
    @GetMapping("/orders/{id}")
    public ResponseEntity<ApiSuccessResponse<OrderDetailResponse>> getOrderById(@PathVariable String id,
                                                                                 HttpServletRequest request) {
        OrderData order = adminGovernanceService.getOrderById(parseUuid(id, "id"));
        return ResponseEntity.ok(ApiSuccessResponse.of(toOrderDetail(order), RequestTrace.from(request)));
    }

    @PatchMapping("/orders/{id}/status")
    public ResponseEntity<ApiSuccessResponse<OrderDetailResponse>> updateOrderStatus(Authentication authentication,
                                                                                      @PathVariable String id,
                                                                                      @Valid @RequestBody OrderStatusUpdateApiRequest request,
                                                                                      HttpServletRequest httpServletRequest) {
        OrderData order = adminGovernanceService.updateOrderStatus(
                parseUuid(id, "id"),
                parseOrderStatus(request.status()),
                CurrentUser.userId(authentication)
        );
        return ResponseEntity.ok(ApiSuccessResponse.of(toOrderDetail(order), RequestTrace.from(httpServletRequest)));
    }

    @DeleteMapping("/orders/{id}")
    public ResponseEntity<Void> deleteOrder(Authentication authentication, @PathVariable String id) {
        adminGovernanceService.deleteOrder(parseUuid(id, "id"), CurrentUser.userId(authentication));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/menu-items/{id}")
    public ResponseEntity<Void> hardDeleteMenuItem(Authentication authentication, @PathVariable String id) {
        adminGovernanceService.hardDeleteMenuItem(parseUuid(id, "id"), CurrentUser.userId(authentication));
        return ResponseEntity.noContent().build();
    }

    private static UUID parseUuid(String raw, String field) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("invalid uuid", Map.of(field, "must be UUID"));
        }
    }

    private static UUID parseNullableUuid(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return parseUuid(raw.trim(), field);
    }

    private static RestaurantStatus parseRestaurantStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return RestaurantStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("invalid restaurant status", Map.of("status", "unknown status value"));
        }
    }

    private static OrderStatus parseOrderStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OrderStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("invalid order status", Map.of("status", "unknown status value"));
        }
    }

    private AdminOrderSummaryResponse toOrderSummary(OrderData order) {
        return new AdminOrderSummaryResponse(
                order.getId(),
                order.getOrderCode(),
                order.getCustomerName(),
                order.getRestaurantName(),
                order.getStatus().name(),
                order.getPaymentStatus().name(),
                order.getTotalAmount(),
                order.getDriverUserId(),
                order.getBatchId()
        );
    }

    private OrderDetailResponse toOrderDetail(OrderData order) {
        return new OrderDetailResponse(
                order.getId(),
                order.getOrderCode(),
                order.getRestaurantId(),
                order.getRestaurantName(),
                order.getCustomerUserId(),
                order.getCustomerName(),
                order.getStatus().name(),
                order.getPaymentMethod().name(),
                order.getPaymentStatus().name(),
                order.getSubtotalAmount(),
                order.getDeliveryFee(),
                order.getTotalAmount(),
                order.getDeliveryAddress(),
                order.getDeliveryLatitude(),
                order.getDeliveryLongitude()
        );
    }
}
