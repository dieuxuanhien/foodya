package com.foodya.backend.infrastructure.adapter.event;

import com.foodya.backend.application.event.MenuItemChangedEvent;
import com.foodya.backend.application.ports.out.CatalogChangeEventPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

@Component
public class SpringCatalogChangeEventPublisher implements CatalogChangeEventPort {

    private final ApplicationEventPublisher applicationEventPublisher;

    public SpringCatalogChangeEventPublisher(ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Override
    public void menuItemChanged(UUID menuItemId) {
        applicationEventPublisher.publishEvent(new MenuItemChangedEvent(Objects.requireNonNull(menuItemId)));
    }
}
