# YESSET home — backend

Spring Boot 4.2 · Java 27 · PostgreSQL 17 · Flyway · Spring JDBC.
Implements the contract `api/openapi.yaml` and the rules in `docs/BACKEND.md` of the frontend repo.

## Run locally

```sh
docker compose up -d                              # PostgreSQL on localhost:5433
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run # API on http://localhost:8080/api/v1
```

The `dev` profile seeds the demo data from `lib/api/mock/data.ts` and allows CORS from the Vite dev server.
Demo accounts: `admin / yesset-admin-2026`, `seller / yesset-seller-2026`.

Frontend: `VITE_API_URL=http://localhost:8080/api/v1` in `.env.local`.

## Build

`./mvnw package` runs the tests and creates `target/yesset-home-0.0.1-SNAPSHOT.jar`.
Maven runs on the JDK from `JAVA_HOME`, which must point to JDK 27.

## Tests

`./mvnw test` (needs Docker: PostgreSQL in Testcontainers). Covers the acceptance checklist (§6).

## Configuration (env)

| Variable | Default | |
|---|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | `jdbc:postgresql://localhost:5433/yesset`, `yesset`, `yesset` | |
| `PORT` | `8080` | |
| `CORS_ALLOWED_ORIGINS` | empty (same origin via proxy) | comma separated |
| `HSTS` | `false` | `true` in production behind HTTPS |
| `FORWARD_HEADERS_STRATEGY` | `none` | `native` behind a reverse proxy (client IP for rate limiting) |
| `PHOTOS_DIR` | `./data/photos` | |
| `PHOTOS_URL_PREFIX` | `/api/v1/photos` | absolute URL if the frontend is on another origin |
| `YESSET_BOOTSTRAP_ADMIN_LOGIN` / `_PASSWORD` / `_NAME` | — | first admin, created only while there are no users |

## Layout

`auth` tokens, sessions, argon2id, login rate limit · `users` · `products` · `catalog` (public) ·
`stock` movements and economics · `settings` (+ public `/showroom`) · `photos` · `supply` · `plan` ·
`common` errors (problem+json), validation, audit log, headers · `bootstrap` first admin, demo seed.
