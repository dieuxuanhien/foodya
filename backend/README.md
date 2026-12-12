# Foodya Backend

Spring Boot backend scaffold for Foodya with integration-ready configuration for:

- Google AI Studio
- Supabase PostgreSQL and Storage S3 credentials
- Goong Maps
- Firebase config
- Open-Meteo (no API key required)

## Prerequisites

- Java 21
- Maven 3.9+

## Configuration

1. Copy `.env.example` to `.env` (already created in this workspace).
2. Keep secrets in local `.env` or `config/api-keys.json`.
3. Do not commit secrets. `.env` and local secret files are git-ignored.

## Run

### Local Docker stack

From `backend/`, with `.env` configured:

```powershell
docker compose -f docker-compose.yml -f docker-compose.local.yml up -d --build
```

The local override uses a dedicated PostgreSQL 17 volume with pgvector, Redis,
and the backend at `http://localhost:8081`. It overrides the external database
URL without changing `.env`. This database has its own migrated/seeded data;
it does not contain your Supabase data. The runtime uses Ubuntu-based Java for
the OR-Tools native library. Docker Compose 2.24.4+ is required for `!override`.

Check `/health/live`, `/health/ready`, and `/swagger-ui.html` on port 8081.
For Flutter web, set `FOODYA_API_BASE_URL=http://localhost:8081` and use web
port 61679 (the default allowed CORS origin). Stop only these services with:

```powershell
docker compose -f docker-compose.yml -f docker-compose.local.yml stop backend db redis
```

Do not remove unrelated orphan containers or existing database volumes.

### Maven

```bash
mvn spring-boot:run
```

## Re-run Migrations + Seed

```bash
cd backend && set -a && source .env && set +a && mvn -Dflyway.cleanDisabled=false -Dflyway.url="$SPRING_DATASOURCE_URL" -Dflyway.user="$SPRING_DATASOURCE_USERNAME" -Dflyway.password="$SPRING_DATASOURCE_PASSWORD" -Dflyway.locations=filesystem:src/main/resources/db/migration org.flywaydb:flyway-maven-plugin:11.7.2:clean org.flywaydb:flyway-maven-plugin:11.7.2:migrate
```

Migration locations:

- SQL migrations: `src/main/resources/db/migration`
- Java Flyway migrations: `src/main/java/db/migration` (package `db.migration`)

## Verify

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Integration key status: `GET /api/v1/system/integrations/status`
- Firebase config probe: `GET /api/v1/system/integrations/firebase-config`
- Supabase config probe: `GET /api/v1/system/integrations/supabase-config`

## Test

```bash
mvn test
```
