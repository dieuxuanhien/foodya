# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

Foodya uses one shared Flutter Material 3 interface on Android and iOS. The platform value names the interface language, not a platform priority; both platforms and all roles have equal product priority.

## Users

- Customers discover restaurants and menu items, place orders, and follow delivery progress.
- Merchants manage restaurants, menus, orders, reviews, and revenue.
- Delivery workers manage assigned orders and delivery progress in the current mobile app.
- Administrators govern platform data and operations through backend APIs. A dedicated admin interface is not present in the current repository.

## Product Purpose

Foodya connects food ordering with the operations needed to fulfill and govern each order. Success means customers can find and order food, while merchants, delivery workers, and administrators can complete their role-specific work reliably.

## Positioning

The current product combines restaurant and menu discovery, contextual recommendations grounded in its own catalog, and role-specific order operations. A broader market differentiation claim has not been confirmed.

## Operating Context

- Customers use location-aware discovery, a cart and checkout flow, order tracking, notifications, reviews, and AI recommendations.
- Merchants work with restaurant profiles, catalog entries, incoming orders, reviews, notifications, and revenue reports.
- Delivery workers use mobile assignment, order, batch, and earnings flows.
- Administrators use role-scoped backend APIs; the `web/` directory is a placeholder.

## Capabilities and Constraints

- The current implementation is the source of truth for product behavior and scope. [The SRS](docs/FOODYA_SRS.md) is an older requirements reference and may differ from implemented features.
- The mobile app is Flutter with Material 3, Bloc/Cubit state management, and go_router role guards. Backend services use Spring Boot and role-scoped APIs.
- Android and iOS share the same Material 3 interface. Preserve role-specific permissions and workflows when changing the experience.
- Delivery has mobile screens in the current code, despite older SRS text describing an API-only simulation.
- Product facts that the code does not establish, including an external market claim, remain open decisions.

## Brand Commitments

- The product name is Foodya.
- Existing logo and app icon assets are in `mobile/assets/branding/`. Preserve these assets unless a later brief changes the identity.

## Evidence on Hand

- Current implementation: `mobile/lib/`, `backend/src/main/`, and the role routes in `mobile/lib/core/router/app_router.dart`.
- Existing product requirements: `docs/FOODYA_SRS.md`, subject to verification against the current code.
- Existing brand assets: `mobile/assets/branding/`.
- No customer testimonials, performance claims, or pricing evidence were established for future design work.

## Product Principles

1. Support each role's real task with equal care.
2. Keep ordering and fulfillment status understandable across the roles involved.
3. Ground recommendations and product claims in available catalog data and verified behavior.
4. Use the current implementation to resolve conflicts with older requirements documents.
