# URL Shortener

A URL shortener workspace with a React/Vite frontend, Spring Boot REST API, and PostgreSQL. The full local stack can add Redis, Kafka click analytics, an Nginx load balancer, Prometheus, Grafana, and Jaeger.

Short codes are Base62 encodings of PostgreSQL sequence values. This makes code creation collision-free while the database is the source of truth. Codes are predictable; use random codes or an opaque-ID scheme if enumeration becomes a concern.

The workspace includes URL search and status filters, custom slugs with availability checks, optional UTM tags and expiration, QR-code downloads, link deletion, and click analytics. The destination preview is derived locally from the URL; it does not fetch remote Open Graph metadata.

## Requirements

- Java 25+
- Maven 3.9+
- Node.js 20+
- Docker Desktop (for the full local stack and PostgreSQL integration tests)

## Run locally

Start the complete local stack:

```powershell
docker compose up --build -d
```

- LinkPulse: http://localhost:8080
- Prometheus: http://localhost:9090
- Grafana: http://localhost:3000 (local default login: `admin` / `admin`)
- Jaeger traces: http://localhost:16686

For backend/frontend hot reload, start `postgres`, `redis`, and (if needed) `kafka` with `docker compose up -d postgres redis kafka`, run the API with Java 25 and `mvn spring-boot:run`, then run `npm install` and `npm run dev` from `frontend`. Kafka analytics is disabled by default for a manually launched API; set `APP_KAFKA_ENABLED=true` and `SPRING_KAFKA_BOOTSTRAP_SERVERS=localhost:9092` if you want to test event processing.

The local database defaults are configured in `backend/src/main/resources/application.properties` (PostgreSQL host port 5433). Override them with `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` when needed. Set `APP_BASE_URL` to change the base URL returned by the create API. Default local Compose credentials and Grafana password are for development only; set `POSTGRES_PASSWORD` and `GRAFANA_PASSWORD` before exposing services outside your machine.

## API

Create a link:

```http
POST /api/links
Content-Type: application/json

{"url":"https://example.com/articles/123"}
```

The response contains the original URL, Base62 code, complete short URL, and timestamps. Custom aliases are optional and must be 3–32 letters, numbers, hyphens, or underscores. Visiting `GET /{code}` returns an HTTP 302 redirect. Expired links return 404. Only absolute HTTP and HTTPS URLs are accepted; URLs are limited to 2,048 characters.

Additional management endpoints are `GET /api/links?page=0&size=50` (paginated), `GET /api/links/availability?alias=...`, `DELETE /api/links/{code}`, and `GET /api/links/{code}/analytics`. Create conflicts return 409; create rate limits return 429 with `Retry-After` when enabled.

Redirect lookups use a narrow database projection and can be cached in Redis. Cache entries are capped by the link's remaining lifetime and are evicted on deletion. Redirect responses include `X-Redirect-Cache: HIT|MISS` for measurement. Kafka click events contain an event ID, code, timestamp, and referrer host (not the visitor IP or full referrer URL); consumer inserts are idempotent and repeated failures go to a dead-letter topic.

## Database and operations

Flyway owns schema creation and upgrades. Hibernate validates the migrated schema instead of changing it. The initial migration safely adopts the existing `short_urls` layout, and subsequent changes use ordered SQL files under `backend/src/main/resources/db/migration`.

The API reads pool sizing from `DB_POOL_MAX_SIZE` and `DB_POOL_MIN_IDLE`; adjust these based on database connection limits and the number of application replicas. A shared PostgreSQL sequence keeps generated IDs unique across app instances. The list API is bounded by `LINKS_MAX_PAGE_SIZE`.

Read [the operations and learning guide](docs/operations-and-learning.md) for k6 load testing, cache comparison, failure experiments, PostgreSQL replication/failover concepts, and backup/recovery. Run a local backup with `.\ops\backup-postgres.ps1`; restoring requires an explicit confirmation, or `-Force` when automated.

The checked-in Kubernetes example is `deploy/kubernetes/linkpulse.yaml`. It provides a three-replica Deployment, in-cluster Service, and HPA, and expects a pre-created `linkpulse-secrets` Secret plus externally managed PostgreSQL, Redis, Kafka, and OpenTelemetry Collector services; replace the example image/hostnames and review resource limits before use.

## Tests and build

Backend integration tests use a PostgreSQL Testcontainer and require a running Docker engine. They are skipped when Docker is unavailable. Use the project JDK 25:

```powershell
cd backend
mvn test
```

Build the frontend:

```powershell
cd frontend
npm run build
```

## Deploy to Render

The root `render.yaml` defines a single Docker web service (React frontend and Spring Boot API on the same origin) and a private PostgreSQL database. It is a single-instance demo; Redis, Kafka analytics, and the monitoring stack are enabled in the local Compose architecture but are not provisioned by this Render Blueprint. The Blueprint uses Render's free plans for a demo deployment. Free web services sleep after 15 minutes without traffic, and free PostgreSQL databases expire after 30 days; do not use this configuration for production data.

1. Push this repository to GitHub.
2. In Render, choose **New → Blueprint**, connect `ansh-Bytes217/URL-Shortener`, and select the `main` branch.
3. Review the Blueprint and create the resources.
4. Open the deployed `linkpulse` service URL. The deployed short links use this same URL.

For production, switch both service plans to paid tiers and use a PostgreSQL plan that does not expire before storing important links.
