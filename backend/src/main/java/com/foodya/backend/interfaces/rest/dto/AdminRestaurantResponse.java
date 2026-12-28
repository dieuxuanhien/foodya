package com.foodya.backend.interfaces.rest.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.foodya.backend.application.dto.RestaurantData;
import com.foodya.backend.interfaces.rest.mapper.CommonApiMapper;
import java.util.UUID;

/** Keep ownership information out of the public restaurant response. */
public record AdminRestaurantResponse(UUID ownerUserId, @JsonUnwrapped RestaurantDetailResponse restaurant) {
    public static AdminRestaurantResponse from(RestaurantData restaurant) {
        return new AdminRestaurantResponse(restaurant.getOwnerUserId(), CommonApiMapper.toRestaurantDetailResponse(restaurant));
    }
}
