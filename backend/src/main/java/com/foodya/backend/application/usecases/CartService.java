package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.ActiveCartView;
import com.foodya.backend.application.dto.CartItemView;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.in.CartUseCase;
import com.foodya.backend.application.ports.out.CartItemPort;
import com.foodya.backend.application.ports.out.CartPort;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import com.foodya.backend.domain.value_objects.CartStatus;
import com.foodya.backend.domain.entities.Cart;
import com.foodya.backend.domain.entities.CartItem;
import com.foodya.backend.domain.entities.MenuItem;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CartService implements CartUseCase {

    private final CartPort cartPort;
    private final CartItemPort cartItemPort;
    private final MenuItemPort menuItemPort;
    private final RestaurantPort restaurantPort;

    public CartService(CartPort cartPort,
                       CartItemPort cartItemPort,
                       MenuItemPort menuItemPort,
                       RestaurantPort restaurantPort) {
        this.restaurantPort = restaurantPort;
        this.cartPort = cartPort;
        this.cartItemPort = cartItemPort;
        this.menuItemPort = menuItemPort;
    }

    public ActiveCartView getActiveCart(UUID customerUserId) {
        return cartPort.findByCustomerUserIdAndStatus(customerUserId, CartStatus.ACTIVE)
                .map(this::toView)
                .orElseGet(ActiveCartView::empty);
    }

    public ActiveCartView addItem(UUID customerUserId, String menuItemIdRaw, int quantity, String note) {
        UUID menuItemId = parseUuid(menuItemIdRaw, "menuItemId");
        if (quantity <= 0) {
            throw new ValidationException("invalid quantity", Map.of("quantity", "must be > 0"));
        }

        MenuItem menuItem = menuItemPort.findById(menuItemId)
                .orElseThrow(() -> new NotFoundException("menu item not found"));
        assertMenuItemOrderable(menuItem);
        assertRestaurantOpen(menuItem.getRestaurantId());

        Cart cart = cartPort.findByCustomerUserIdAndStatus(customerUserId, CartStatus.ACTIVE)
                .orElseGet(() -> createActiveCart(customerUserId, menuItem.getRestaurantId()));
        Cart scopedCart = ensureRestaurantScope(cart, menuItem.getRestaurantId());

        CartItem line = cartItemPort.findByCartIdAndMenuItemId(scopedCart.getId(), menuItemId)
                .orElseGet(() -> {
                    CartItem item = new CartItem();
                    item.setCartId(scopedCart.getId());
                    item.setMenuItemId(menuItemId);
                    item.setQuantity(0);
                    item.setUnitPriceSnapshot(menuItem.getPrice());
                    return item;
                });

        line.increaseQuantity(quantity);
        line.setNote(note);
        cartItemPort.save(line);

        return toView(scopedCart);
    }

    public ActiveCartView updateItem(UUID customerUserId, String menuItemIdRaw, int quantity, String note) {
        UUID menuItemId = parseUuid(menuItemIdRaw, "menuItemId");

        Cart cart = requiredActiveCart(customerUserId);
        CartItem line = cartItemPort.findByCartIdAndMenuItemId(cart.getId(), menuItemId)
                .orElseThrow(() -> new NotFoundException("cart item not found"));

        if (quantity > line.getQuantity()) {
            assertRestaurantOpen(cart.getRestaurantId());
        }
        line.updateQuantity(quantity);
        line.setNote(note);
        cartItemPort.save(line);

        return toView(cart);
    }

    public ActiveCartView removeItem(UUID customerUserId, String menuItemIdRaw) {
        UUID menuItemId = parseUuid(menuItemIdRaw, "menuItemId");
        Cart cart = requiredActiveCart(customerUserId);
        CartItem line = cartItemPort.findByCartIdAndMenuItemId(cart.getId(), menuItemId)
                .orElseThrow(() -> new NotFoundException("cart item not found"));
        cartItemPort.delete(line);
        return toView(clearRestaurantScopeIfEmpty(cart));
    }

    public ActiveCartView clearActiveCart(UUID customerUserId) {
        Cart cart = requiredActiveCart(customerUserId);
        cartItemPort.deleteByCartId(cart.getId());
        return toView(clearRestaurantScopeIfEmpty(cart));
    }

    private Cart requiredActiveCart(UUID customerUserId) {
        return cartPort.findByCustomerUserIdAndStatus(customerUserId, CartStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("active cart not found"));
    }

    private Cart createActiveCart(UUID customerUserId, UUID restaurantId) {
        Cart cart = new Cart();
        cart.setCustomerUserId(customerUserId);
        cart.setRestaurantId(restaurantId);
        cart.setStatus(CartStatus.ACTIVE);
        return cartPort.save(cart);
    }

    private Cart ensureRestaurantScope(Cart cart, UUID restaurantId) {
        if (cart.getRestaurantId() == null) {
            cart.setRestaurantId(restaurantId);
            return cartPort.save(cart);
        }

        // BR29: active cart must be scoped to a single restaurant.
        cart.validateRestaurantScope(restaurantId);
        return cart;
    }

    private Cart clearRestaurantScopeIfEmpty(Cart cart) {
        if (cartItemPort.findByCartId(cart.getId()).isEmpty() && cart.getRestaurantId() != null) {
            cart.setRestaurantId(null);
            cart = cartPort.save(cart);
        }

        return cart;
    }

    private ActiveCartView toView(Cart cart) {
        List<CartItemView> items = cartItemPort.findByCartId(cart.getId()).stream()
            .map(item -> {
                String menuItemName = menuItemPort.findById(item.getMenuItemId())
                    .map(MenuItem::getName)
                    .orElse("Unknown item");

                return new CartItemView(
                    item.getMenuItemId(),
                    menuItemName,
                    item.getQuantity(),
                    item.getUnitPriceSnapshot(),
                    item.calculateLineTotal(),
                    item.getNote());
            })
                .toList();

        // Load items into cart for domain calculations
        cart.setItems(cartItemPort.findByCartId(cart.getId()));

        return new ActiveCartView(
                cart.getId(),
                cart.getRestaurantId(),
            null,
                cart.calculateSubtotal(),
                cart.getTotalItemCount(),
                items
        );
    }

    private static UUID parseUuid(String raw, String field) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("invalid uuid", Map.of(field, "must be a valid UUID"));
        }
    }

    private void assertRestaurantOpen(UUID id) {
        if (id == null || restaurantPort.findById(id)
                .filter(shop -> shop.getStatus() == RestaurantStatus.ACTIVE && shop.isOpen()).isEmpty()) {
            throw new ValidationException("restaurant is closed", Map.of("restaurantId", "must be open"));
        }
    }

    private static void assertMenuItemOrderable(MenuItem menuItem) {
        if (!menuItem.isOrderable()) {
            throw new ValidationException("menu item is not orderable", Map.of("menuItemId", "inactive or unavailable"));
        }
    }
}
