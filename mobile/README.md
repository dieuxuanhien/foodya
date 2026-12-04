# Foodya Mobile

## Goong maps in Delivery

Order and batch details render the Goong vector basemap using MapLibre on Android
and iOS. Known pickup and delivery coordinates are shown as orange and green
markers. Invalid/zero coordinates are omitted. No straight-line route is inferred
from the markers. When no coordinates exist, the map shows a Ho Chi Minh City
overview, explicitly labeled as an overview.

Create a **Maptiles Key** in the Goong dashboard (https://account.goong.io/).
This differs from the backend REST API key used for routing and distance matrices.
Do not place the backend REST key in the Flutter app.

Copy `.env.example` to `.env` if you do not already have one. Set the Maptiles Key
alongside your API base URL:

```dotenv
FOODYA_GOONG_MAPTILES_KEY=your_maptiles_key
```

Then run from `mobile/`:

```powershell
flutter run --dart-define-from-file=.env
```

For release builds, pass the same define file to `flutter build appbundle` or
`flutter build ipa`. The local file is ignored by Git. The map key is a client
credential and is included in the app build; apply the supported Goong key
restrictions for your application. Flutter reads `.env` at build time; it is not
automatically loaded by a plain `flutter run`. A key change requires rebuilding the app.
The style URL is configured in `lib/core/config/goong_map_config.dart`.
Missing keys show an unavailable state; map initialization failures time out
with a retry action. Live tile loading requires a valid key and device network.

Initial Flutter scaffold for Foodya mobile with one app and role-based login switch for Customer and Merchant.

## Stack

- Flutter + Material 3
- flutter_bloc for state management
- go_router for route configuration and role guards

## Implemented Auth Scope

- FR01 Register account
- FR02 Login
- FR03 Refresh session token
- FR26 Logout all sessions

Auth requests target backend endpoints under /api/v1/auth and persist tokens in secure storage.

## API Base URL

The app reads `FOODYA_API_BASE_URL` first. If it is not provided, it uses
platform-specific development defaults from `lib/core/config/app_config.dart`.

- Default on Android emulator: `http://10.0.2.2:8000`
- Default on web: `http://localhost:8000`
- Default on iOS/desktop: `http://localhost:8080`

Override at build/run time when your backend uses a different host or port:

```bash
flutter run --dart-define=FOODYA_API_BASE_URL=http://<host>:8080
```

For Android emulator, use `10.0.2.2` instead of `localhost` to reach a backend
running on the host machine.

## Run

1. Install dependencies:

   flutter pub get

2. Start app:

   flutter run

## Quality

- flutter analyze
- flutter test

## Structure

- lib/core
  - auth: role and session state
  - router: app router and route refresh listener
  - theme: central app theme
- lib/features
  - auth: login repository, cubit, and role login page
  - customer: customer home scaffold
  - merchant: merchant home scaffold

## Requirements Source

- Use docs/FOODYA_SRS.md as source of truth for feature expansion.
