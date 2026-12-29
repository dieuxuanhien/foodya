package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.PaginatedResult;
import com.foodya.backend.domain.entities.MenuItem;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MenuItemPort {

    List<MenuItem> findByRestaurantIdAndActiveTrueAndAvailableTrueAndDeletedAtIsNull(UUID restaurantId);

    List<MenuItem> findByActiveTrueAndDeletedAtIsNullAndNameContainingIgnoreCase(String keyword);

    List<MenuItem> findByActiveTrueAndAvailableTrueAndDeletedAtIsNull();

    PaginatedResult<MenuItem> findByRestaurantIdAndActiveTrueAndDeletedAtIsNull(UUID restaurantId, int page, int size);

    /** Restrict a chat lookup before hydrating menu metadata. Include a price anchor if needed. */
    List<MenuItem> findRecommendationItems(Collection<UUID> restaurantIds, BigDecimal minPrice,
                                           BigDecimal maxPrice, UUID anchorId);

    Optional<MenuItem> findById(UUID id);

    MenuItem save(MenuItem menuItem);
}
