# Real-Time Analytics Platform

A self-service analytics dashboard platform: connect files or APIs, build charts, and watch dashboards update live.
See [docs/roadmap.md](docs/roadmap.md) for the phased plan.

## Stack

| Part | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4.1, Spring Security + JWT, Spring Data JPA, Flyway, Actuator |
| Frontend | React 19, Vite, Material UI, React Router, Axios |
| Database | PostgreSQL 17 in Docker (configuration only, per the plan) |
| Cache | Redis 7 in Docker (used from Phase 2) |
| CI | GitHub Actions |

## Repository layout

```
backend/              Spring Boot API
frontend/             React + Vite app
docker-compose.yml    PostgreSQL, Redis, and optional app containers
.env.example          Template for local secrets (copy to .env)
.github/workflows/    CI pipeline
docs/                 Roadmap and planning notes
```

## Prerequisites

- JDK 25 (for example Eclipse Temurin 25)
- Maven 3.9+
- Node.js 22+
- Docker Desktop (or Docker Engine with the Compose plugin)

## First-time setup

1. **Create your local secrets file**

   ```bash
   cp .env.example .env
   ```

   Open `.env` and replace every `change-me` value. Generate the JWT key with:

   ```bash
   openssl rand -base64 48
   ```

2. **Start PostgreSQL and Redis**

   ```bash
   docker compose up -d
   docker compose ps        # both should show "healthy"
   ```

3. **Run the backend** (port 8080)

   ```bash
   cd backend
   mvn spring-boot:run
   ```

   Flyway creates the tables on first start, and the first Admin account is created from
   `ADMIN_EMAIL` and `ADMIN_PASSWORD`. Check it is up: <http://localhost:8080/actuator/health>.

4. **Run the frontend** (port 5173)

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

   Open <http://localhost:5173> and sign in with the Admin account from `.env`.

### Run everything in Docker instead

```bash
docker compose --profile app up -d --build
```

The app is then at <http://localhost:3000>.

## Tests

```bash
cd backend  && mvn verify
cd frontend && npx vitest run
```

## Security in place from day one

- Passwords stored only as BCrypt hashes (cost 12)
- Stateless JWT authentication; the signing key must be at least 256 bits and has no default
- Every endpoint requires a token except `POST /auth/login` and `GET /actuator/health`
- Login errors never reveal whether an email exists
- CORS limited to the origins in `CORS_ALLOWED_ORIGINS`
- Error responses never include stack traces; Actuator exposes health only, without details
- No default credentials: the first Admin comes from `.env`, which is git-ignored
- PostgreSQL and Redis ports bound to `127.0.0.1` only; Redis requires a password
- Containers run as non-root (backend) and send security headers (both)
- Database schema changed only through versioned Flyway migrations

## API so far

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/auth/login` | No | Returns a JWT and the user |
| GET | `/auth/me` | Yes | Returns the signed-in user |
| GET | `/actuator/health` | No | Health check |
