# LinkPulse operations and engineering notes

## What is implemented

The local Compose stack runs two stateless Spring Boot instances behind Nginx. PostgreSQL is the source of truth; its sequence provides globally coordinated IDs. Redis is shared by both instances for redirect caching and create-request rate limiting. Kafka receives click events and a consumer persists them idempotently to PostgreSQL. Prometheus scrapes application, PostgreSQL, and Kafka exporters; Grafana provisions a service dashboard, and Jaeger receives OTLP traces.

The Redis cache is deliberately a performance optimization, not a second source of truth. If Redis lookup/population fails, redirects fall back to PostgreSQL and a warning plus a metric is recorded. Deletion requires successful cache invalidation; if Redis is unavailable, the database transaction rolls back and the API returns 503 rather than allowing a stale cached redirect. Rate limiting is different: when enabled, creation fails with 503 if Redis is unavailable rather than silently bypassing the configured limit. Cache keys have bounded TTLs and use the earlier of the configured maximum or a link's expiration.

Kafka publication is asynchronous so a broker outage does not block a redirect. The producer uses `acks=all`, retries, and idempotence; the consumer retries database failures and routes exhausted messages to `link-clicks.DLT`. Each event has a stable event ID for producer retries, and the database primary key makes consumer replay idempotent. Local Compose uses a single Kafka broker and is not a production durability configuration.

## PostgreSQL study and query checks

Flyway migrations are in `backend/src/main/resources/db/migration`. The initial migration creates the schema on a new database and safely adds missing indexes/sequence objects when adopting the prior Hibernate-created schema. Hibernate runs in `validate` mode.

Inspect the access paths with a representative dataset:

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT code, original_url, expires_at
FROM short_urls
WHERE code = 'example-code'
  AND (expires_at IS NULL OR expires_at > now());

EXPLAIN (ANALYZE, BUFFERS)
SELECT id, code, original_url, created_at, expires_at
FROM short_urls
ORDER BY created_at DESC, id DESC
LIMIT 50 OFFSET 0;
```

The unique code index supports lookup; the `(created_at DESC, id DESC)` index supports stable newest-first pagination; the partial expiry index is available for expiry maintenance queries. Redirects use a three-column projection rather than hydrating the entity. List sizes are configurable using `LINKS_PAGE_SIZE` and capped by `LINKS_MAX_PAGE_SIZE`.

HikariCP uses configurable `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE`, `DB_POOL_CONNECTION_TIMEOUT_MS`, and `DB_POOL_VALIDATION_TIMEOUT_MS`. Keep the sum of maximum pools across app replicas below the database connection budget, with capacity reserved for migrations, backups, administration, and monitoring. Increase pool sizes only after measurement.

## k6 baseline and Redis comparison

Create a link, then run the redirect baseline against the public load-balancer URL:

```powershell
$env:BASE_URL = "http://localhost:8080"
$env:SHORT_CODE = "your-existing-code"
k6 run .\performance\k6\redirect-baseline.js
```

The script warms the short code, checks 302 responses and `Location`, and reports request duration, custom redirect latency, and Redis HIT/MISS counts. It includes a low-load p95 guardrail; record the actual p50/p95/p99 and error rate rather than treating a local laptop's result as a production SLO.

To establish a link-creation throughput baseline against a disposable database, disable rate limiting first (otherwise 429s are the expected protection, not an application throughput result):

```powershell
$env:APP_RATE_LIMIT_ENABLED = "false"
docker compose up -d --force-recreate linkpulse-1 linkpulse-2
k6 run .\performance\k6\create-baseline.js
$env:APP_RATE_LIMIT_ENABLED = "true"
docker compose up -d --force-recreate linkpulse-1 linkpulse-2
```

The create test adds rows and is not a destructive cleanup test; use a disposable database and rebuild/reset it between comparable runs.

To compare cache modes, run the same test and code with each configuration:

```powershell
$env:APP_CACHE_ENABLED = "true"
docker compose up -d --force-recreate linkpulse-1 linkpulse-2
k6 run .\performance\k6\redirect-baseline.js

$env:APP_CACHE_ENABLED = "false"
docker compose up -d --force-recreate linkpulse-1 linkpulse-2
k6 run .\performance\k6\redirect-baseline.js
```

Restore the default after comparing:

```powershell
Remove-Item Env:APP_CACHE_ENABLED
docker compose up -d --force-recreate linkpulse-1 linkpulse-2
```

Use the same code, request count, stages, machine, and database state. Warm-cache results are not comparable to cold-cache results. The k6 test is intentionally opt-in and is not part of Maven/Node builds.

## Observability

- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000` (development default `admin` / `admin`)
- Jaeger: `http://localhost:16686`

Example PromQL:

```promql
sum(rate(http_server_requests_seconds_count{status=~"4..|5.."}[5m]))
histogram_quantile(0.95, sum(rate(http_server_requests_seconds_bucket{uri=~"/{code}"}[5m])) by (le))
sum(rate(linkpulse_redirects_total{cache="hit"}[5m])) / clamp_min(sum(rate(linkpulse_redirects_total[5m])), 1)
sum(rate(linkpulse_database_query_seconds_sum[5m])) / clamp_min(sum(rate(linkpulse_database_query_seconds_count[5m])), 1)
sum(kafka_consumergroup_lag{consumergroup="linkpulse-analytics"})
```

Spring HTTP and JVM metrics, custom creation/redirect/cache/database-query metrics, Hikari pool gauges, Postgres exporter metrics, and Kafka consumer lag are scraped. Traces are exported over OTLP/HTTP to Jaeger in Compose. JSON console logging is enabled by the `prod` Spring profile.

Do not expose Actuator or Prometheus directly to the public internet. The Compose Nginx proxy blocks `/actuator`; Prometheus reaches each app on the private Compose network. Keep Grafana, Prometheus, Jaeger, Redis, Kafka, and PostgreSQL on trusted networks and change the development Grafana/PostgreSQL credentials before any shared deployment.

## Failure experiments

Run these only against the disposable local Compose stack:

1. Stop one application instance with `docker compose stop linkpulse-1`. Requests through Nginx should continue through `linkpulse-2`; restore it with `docker compose start linkpulse-1`.
2. Stop Redis with `docker compose stop redis`. Redirects should fall back to PostgreSQL; link creation and deletion should return 503 because distributed rate limiting and cache invalidation are enabled. Verify deletion did not remove the database row. Restart Redis and verify the cache warms again.
3. Stop Kafka with `docker compose stop kafka`. Redirects should still return 302; asynchronous publisher failures should be logged and counted. Restart Kafka and check that newly produced click events appear in analytics.
4. Stop PostgreSQL with `docker compose stop postgres`. Readiness should fail and DB-dependent operations should return errors, not success-shaped fallbacks. Restart it and verify migrations/health before sending traffic.
5. To observe retry/DLT behavior, make the analytics consumer's database unavailable in an isolated test environment, publish a click, and inspect `link-clicks.DLT` after the configured retries. Never run this test against real analytics data.

The local PostgreSQL and Kafka services are single-node development services. For production failover, use a managed PostgreSQL HA configuration with tested point-in-time recovery and documented promotion procedures, plus a replicated Kafka deployment. PostgreSQL replicas are normally asynchronous: measure replication lag, send writes and read-after-write operations to the primary, and define how stale redirect/analytics reads may be. This app currently routes reads and writes to the configured primary; read-replica routing is not enabled.

## Backup and restore

Create a custom-format local backup:

```powershell
.\ops\backup-postgres.ps1
```

Restore a verified backup into the current local database (this replaces objects/data in that database):

```powershell
.\ops\restore-postgres.ps1 -BackupFile .\backups\linkpulse-20261210T120000Z.dump
```

The restore script prompts for the exact word `RESTORE`; automation must pass `-Force`. Keep backups outside the database host, encrypt them according to the data policy, and regularly test restoration into a clean database. A successful `pg_dump` is not proof of recoverability.

## Kubernetes deployment

`deploy/kubernetes/linkpulse.yaml` provides a three-replica Deployment, readiness/liveness/startup probes, a load-balanced Service, resource requests/limits, and CPU HPA. It assumes managed PostgreSQL, Redis, Kafka, and an OTLP Collector are already reachable. Create the namespace/manifest and secret values securely; do not commit credentials:

```powershell
kubectl apply -f .\deploy\kubernetes\linkpulse.yaml
kubectl create secret generic linkpulse-secrets -n linkpulse `
  --from-literal=database-username="$env:LINKPULSE_DB_USER" `
  --from-literal=database-password="$env:LINKPULSE_DB_PASSWORD"
```

Replace the example image, URL, database hostname, collector address, secrets, and resource sizing. Add TLS/Ingress, NetworkPolicies, external-secret management, and managed observability before using this as a production deployment. Kubernetes manifests are a deployment starting point, not a complete secure cluster configuration.
