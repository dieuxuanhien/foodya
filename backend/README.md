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

## SePay Sandbox

Run `scripts/sepay-demo.sh` from this directory and open [the local demo](http://127.0.0.1:8080/sepay-demo).
See [SePay Sandbox setup and API contract](docs/SEPAY_SANDBOX.md) for the isolated H2 seed, webhook, payment checks and limits.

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

After migration V46 is applied to an existing database, trigger a catalog embedding rebuild
with an admin token:

```bash
curl -X POST http://localhost:8080/api/v1/admin/ai/rebuild-catalog-embeddings \
  -H "Authorization: Bearer $ADMIN_JWT"
```

V46 removes the old vectors for its corrected nearby seed catalog so they cannot be retrieved
with stale names or dish context; this rebuild repopulates them from the new menu metadata.

## Verify

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Integration key status: `GET /api/v1/system/integrations/status`
- Firebase config probe: `GET /api/v1/system/integrations/firebase-config`
- Supabase config probe: `GET /api/v1/system/integrations/supabase-config`

## Test

```bash
mvn test
```

### Rehearse recommendations without Flash

Run the application from this directory with the following override to skip text generation.
The default remains enabled. Search may still use one query embedding per turn. Catalog indexing
has its own embedding requests.

```bash
FOODYA_AI_GENERATION_ENABLED=false mvn spring-boot:run
```

Chat keeps at most five suggestions. The customer budget covers food before delivery fees.
A group amount is shared across the requested portions unless the customer specifies a
per-person price. Distances in suggestions are straight-line estimates. Checkout verifies
the route against both the platform limit and the restaurant limit.

### RAG evaluation harness (#17)

The retrieval-quality harness runs the shipped `AiRetrievalUseCase` seam against the 80-query
golden set (`src/test/resources/rag/golden-set.json`) over the seeded catalog
(`src/test/resources/rag/eval-catalog.json`). It needs a real PostgreSQL with pgvector, provided
by Testcontainers, so it is **excluded from the default build**:

```bash
mvn -DskipTests test-compile          # always: compile the harness
mvn -Prag-eval test                   # run only the tagged rag-eval suite
```

Docker (or a podman socket via `DOCKER_HOST`) is required. When Docker is unavailable the suite is
skipped rather than failing the build. Each run writes a diffable report to
`target/rag-eval/report.json` (deterministic ordering; latency fields are machine-dependent).

Embeddings default to a deterministic offline hashing backend so the harness runs without a
provider key. To measure the real model instead:

```bash
FOODYA_EVAL_EMBEDDING=google GOOGLE_AI_STUDIO_API_KEY=... mvn -Prag-eval test
```

The report records which backend produced the numbers. Measured configurations: the shipped
default (`vector-only`) and the opt-in lexical + RRF path (`hybrid-rrf`), toggled inside the
evaluation database only.

Report schema 2 scores up to ten retrieved candidates. Recall@10 averages the fraction
of distinct expected names found per scored query variant. MRR uses the first expected
name. Candidate validity measures the structured constraints in the fixtures. The harness
does not score generated answers or measure HTTP latency.
Forbidden items fail the evaluation. The report includes a ranking pass flag.
Use `mvn -Prag-eval -Dfoodya.eval.enforceRanking=true test` to enforce Recall@10 ≥ 0.80
and MRR@10 ≥ 0.70 for both configurations.
