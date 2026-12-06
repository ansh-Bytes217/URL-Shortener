# URL Shortener

A URL shortener workspace with a React/Vite frontend, Spring Boot REST API, and PostgreSQL.

Short codes are Base62 encodings of PostgreSQL sequence values. This makes code creation collision-free while the database is the source of truth. Codes are predictable; use random codes or an opaque-ID scheme if enumeration becomes a concern.

The workspace includes URL search and status filters, custom slugs with availability checks, optional UTM tags and expiration, QR-code downloads, and link deletion. The destination preview is derived locally from the URL; it does not fetch remote Open Graph metadata. Click analytics are not enabled yet, so the analytics drawer explains that limitation instead of displaying fabricated data.

## Requirements

- Java 21+
- Maven 3.9+
- Node.js 20+
- Docker Desktop (for PostgreSQL)

## Run locally

Start PostgreSQL:

```powershell
docker compose up -d postgres
```

In a second terminal, start the API:

```powershell
cd backend
mvn spring-boot:run
```

In a third terminal, install frontend dependencies and start the UI:

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. The API is available at http://localhost:8080.

The local database defaults are configured in `backend/src/main/resources/application.properties` (PostgreSQL host port 5433). Override them with `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` when needed. Set `APP_BASE_URL` to change the base URL returned by the create API.

## API

Create a link:

```http
POST /api/links
Content-Type: application/json

{"url":"https://example.com/articles/123"}
```

The response contains the original URL, Base62 code, complete short URL, and timestamps. Custom aliases are optional and must be 3–32 letters, numbers, hyphens, or underscores. Visiting `GET /{code}` returns an HTTP 302 redirect. Expired links return 404. Only absolute HTTP and HTTPS URLs are accepted; URLs are limited to 2,048 characters.

Additional management endpoints are `GET /api/links`, `GET /api/links/availability?alias=...`, and `DELETE /api/links/{code}`.

## Tests and build

Backend integration tests use a PostgreSQL Testcontainer and require a running Docker engine. They are skipped when Docker is unavailable:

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

The root `render.yaml` defines a single Docker web service (React frontend and Spring Boot API on the same origin) and a private PostgreSQL database. The Blueprint uses Render's free plans for a demo deployment. Free web services sleep after 15 minutes without traffic, and free PostgreSQL databases expire after 30 days; do not use this configuration for production data.

1. Push this repository to GitHub.
2. In Render, choose **New → Blueprint**, connect `ansh-Bytes217/URL-Shortener`, and select the `main` branch.
3. Review the Blueprint and create the resources.
4. Open the deployed `linkpulse` service URL. The deployed short links use this same URL.

For production, switch both service plans to paid tiers and use a PostgreSQL plan that does not expire before storing important links.
