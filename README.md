# React JWT Auth — Spring Boot 3 + React 19 reference

A small, self-contained reference implementation of JWT authentication and role-based
authorization:

- **`backend/`** — Java 21 / Spring Boot 3.5.3 REST API with stateless JWT access tokens
  (HS256, JJWT 0.12.6), rotating single-use refresh tokens persisted in the database, and
  `ROLE_USER` / `ROLE_MODERATOR` / `ROLE_ADMIN` authorization.
- **`frontend/`** — React 19 + TypeScript + Vite 7 single-page app with React Router 7,
  an Axios client that attaches the bearer token and transparently refreshes it once on
  `401`, and role-gated routes.

This replaces the legacy Create React App tutorial app (see
[Legacy files](#legacy-files)).

## Contents

- [Architecture](#architecture)
- [Authentication sequence](#authentication-sequence)
- [Backend](#backend)
  - [Endpoints](#endpoints)
  - [Roles and authorization rules](#roles-and-authorization-rules)
  - [Error payload](#error-payload)
  - [Configuration](#configuration)
  - [Dev seeding](#dev-seeding)
- [Frontend](#frontend)
  - [Routes](#routes)
  - [API client and token handling](#api-client-and-token-handling)
- [Running locally](#running-locally)
- [Testing](#testing)
- [Security notes](#security-notes)
- [Legacy files](#legacy-files)

## Architecture

```mermaid
flowchart LR
  subgraph Browser["Browser — React 19 SPA (frontend/)"]
    UI["Pages and Layout<br/>/ /login /register /profile<br/>/boards/user /boards/moderator /boards/admin"]
    PR["ProtectedRoute<br/>session + role guard"]
    CTX["AuthContext<br/>user, initializing, hasRole, signin, signout"]
    LS["tokenStorage<br/>localStorage: accessToken, refreshToken, user"]
    APIC["api/client.ts (Axios)<br/>Bearer interceptor<br/>single-flight refresh + one retry"]
    SVC["authService / boardService"]
    UI --> PR --> CTX --> SVC --> APIC --> LS
  end

  subgraph Server["Backend — Spring Boot 3.5.3 (backend/)"]
    SEC["SecurityFilterChain<br/>stateless, CSRF off, CORS /api/**"]
    JWT["JwtAuthenticationFilter + JwtUtils<br/>HS256 parse, issuer + expiry check"]
    AUD["AuthController /api/auth/**<br/>signup, signin, refresh, logout"]
    USR["UserController<br/>/api/user/me, /api/moderator/panel, /api/admin/panel"]
    AS["AuthService<br/>BCrypt passwords, token issuing"]
    RTS["RefreshTokenService<br/>SHA-256 hashes, rotation, family revocation"]
    DB[("H2 in-memory DB<br/>users, refresh_tokens")]
    SEC --> JWT --> USR
    SEC --> AUD --> AS --> RTS --> DB
    AS --> DB
  end

  APIC -->|"POST /api/auth/signup, /signin, /refresh, /logout"| AUD
  APIC -->|"GET /api/user/me, /api/moderator/panel, /api/admin/panel with Authorization: Bearer access token"| USR
```

## Authentication sequence

```mermaid
sequenceDiagram
  autonumber
  participant U as User
  participant SPA as React SPA (AuthContext + api/client)
  participant API as Spring Boot API
  participant DB as Database

  U->>SPA: Submit signup form (/register)
  SPA->>API: POST /api/auth/signup {username, email, password}
  API->>DB: save user with BCrypt hash, ROLE_USER only
  API-->>SPA: 201 Created + user DTO (no tokens)
  SPA-->>U: Redirect to /login with a confirmation message

  U->>SPA: Submit signin form (/login)
  SPA->>API: POST /api/auth/signin {username, password}
  API->>DB: verify BCrypt hash, create refresh-token family (hash stored)
  API-->>SPA: 200 {accessToken, refreshToken, tokenType, expiresIn, user}
  SPA->>SPA: saveSession() to localStorage, set user in AuthContext
  SPA-->>U: Navigate to requested page (or /profile)

  U->>SPA: Open a protected route (/profile, /boards/**)
  SPA->>API: GET /api/user/me with Authorization: Bearer <accessToken>
  API-->>SPA: 200 user DTO (401 when missing/invalid/expired)

  Note over SPA,API: Access token expires
  SPA->>API: GET /api/... -> 401
  SPA->>API: POST /api/auth/refresh {refreshToken} (one shared in-flight call)
  API->>DB: mark old token revoked + replacedByHash, issue new token in same family
  API-->>SPA: 200 {new accessToken, new refreshToken, user}
  SPA->>API: retry the original request once with the new access token
  API-->>SPA: 200 requested resource

  U->>SPA: Click "Sign out"
  SPA->>API: POST /api/auth/logout {refreshToken}
  API->>DB: mark refresh token revoked
  API-->>SPA: 204 No Content (401 if the token was unknown or already revoked)
  SPA->>SPA: clear localStorage and drop the user
```

## Backend

Spring Boot 3.5.3 on Java 21, H2 in-memory database, JPA/Hibernate, Spring Security,
Bean Validation, JJWT 0.12.6.

### Endpoints

All request and response bodies are JSON. Error responses always use the
[error payload](#error-payload).

| Method | Path | Auth | Request body | Success | Errors |
| --- | --- | --- | --- | --- | --- |
| `POST` | `/api/auth/signup` | none | `{ "username": string, "email": string, "password": string }` | `201 Created` + user DTO (`id`, `username`, `email`, `roles`) — never a token pair | `400` validation, `409` username or email already taken |
| `POST` | `/api/auth/signin` | none | `{ "username": string, "password": string }` | `200 OK` + auth payload (below) | `400` validation, `401` `Invalid username or password` |
| `POST` | `/api/auth/refresh` | none | `{ "refreshToken": string }` | `200 OK` + rotating auth payload | `400` validation, `401` unknown / expired / already-rotated token |
| `POST` | `/api/auth/logout` | none | `{ "refreshToken": string }` | `204 No Content`, empty body | `400` validation, `401` unknown or already-revoked token |
| `GET` | `/api/user/me` | any authenticated user | — | `200 OK` + user DTO | `401` unauthenticated or invalid token |
| `GET` | `/api/moderator/panel` | `ROLE_MODERATOR` or `ROLE_ADMIN` | — | `200 OK` + `{message, principal, permissions[]}` | `401` unauthenticated, `403` insufficient role |
| `GET` | `/api/admin/panel` | `ROLE_ADMIN` | — | `200 OK` + `{message, principal, permissions[]}` | `401` unauthenticated, `403` insufficient role |

Other paths require authentication (`anyRequest().authenticated()`), and `OPTIONS /**` is
permitted for CORS preflight.

**Auth payload** (`200` from `/signin` and `/refresh`):

```json
{
  "accessToken": "<HS256 JWT>",
  "refreshToken": "<opaque 256-bit random value, base64url>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": { "id": 1, "username": "alice", "email": "alice@example.com", "roles": ["ROLE_USER"] }
}
```

`expiresIn` is the access-token lifetime in seconds (900 = 15 minutes with the default TTL).

**Access tokens** are signed with HS256 and carry `sub` (username), `roles`, `iss`, `iat`,
`exp` and a random `jti`. The API validates the signature, the `HS256` algorithm, the
issuer and the expiry, then loads the user from the database — authorities always come from
the stored roles, so a forged or stale `roles` claim cannot grant access on its own, and a
token for a deleted user is rejected.

**Refresh tokens** are opaque random values. Only their SHA-256 hash is stored, never the
raw value. Each `signin` opens a new token family; `refresh` revokes the presented token,
records the hash of its replacement and issues a new pair in the same family. Presenting an
already-rotated token is treated as theft and revokes the whole family, answering `401`.
Presenting an expired token also answers `401`.

**`POST /api/auth/logout` is deliberately not idempotent.** It revokes the presented
refresh token and returns `204`. Calling it a second time, or with a token that never
existed, returns `401`. The frontend clears its local session either way, so a browser is
never stuck half signed-in.

### Roles and authorization rules

| Role | Granted by | Can read |
| --- | --- | --- |
| `ROLE_USER` | `POST /api/auth/signup` (always, and only this role) | `/api/user/me` |
| `ROLE_MODERATOR` | seed data or direct database update | `/api/user/me`, `/api/moderator/panel` |
| `ROLE_ADMIN` | seed data or direct database update | `/api/user/me`, `/api/moderator/panel`, `/api/admin/panel` |

`signup` ignores any client-supplied roles: the request DTO has no roles field, so a
request body containing `"roles": ["ROLE_ADMIN"]` still creates a plain `ROLE_USER`.
Privilege escalation requires database or seed configuration, never a self-service request.

### Error payload

Every failure — controller advice and the security entry point/access-denied handler —
renders the same JSON shape:

```json
{
  "timestamp": "2024-01-01T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "details": [{ "field": "password", "message": "password must be at least 8 characters" }]
}
```

`details` is present only for validation failures. Validation rules: `username` 3–20
characters, `email` a valid address of at most 254 characters, `password` 8–100 characters.

### Configuration

All settings live in `backend/src/main/resources/application.yml` and are overridable with
environment variables. See `backend/.env.example` for a copyable template.

| Variable | Default | Purpose |
| --- | --- | --- |
| `APP_JWT_SECRET` | development-only placeholder | Base64-encoded HMAC-SHA256 key that must decode to at least 32 bytes (256 bits). **Must** be replaced in any real deployment. |
| `APP_JWT_ISSUER` | `react-jwt-auth` | `iss` claim written into and required from access tokens |
| `APP_JWT_ACCESS_TOKEN_TTL` | `15m` | access-token lifetime (Spring Boot duration syntax) |
| `APP_JWT_REFRESH_TOKEN_TTL` | `7d` | refresh-token lifetime |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | comma-separated origins allowed to call `/api/**` |
| `APP_SEED_ENABLED` | `false` | enables the optional demo-account seeding described below |
| `APP_SEED_PASSWORD` | empty | password used for every seeded demo account; no default exists |
| `SERVER_PORT` | `8080` | HTTP port |
| `SPRING_DATASOURCE_URL` | `jdbc:h2:mem:reactjwtauth;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE` | JDBC URL |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | `sa` / empty | database credentials |
| `SPRING_JPA_DDL_AUTO` | `update` | Hibernate schema mode |

Generate a production secret with:

```bash
openssl rand -base64 32
```

The application refuses to start when `APP_JWT_SECRET` is missing or blank, or when the key
decoded from it (Base64, falling back to the raw UTF-8 bytes) is shorter than 32 bytes. CORS
allows the methods
`GET, POST, PUT, PATCH, DELETE, OPTIONS`, the headers
`Authorization, Content-Type, Accept, Origin, X-Requested-With`, exposes `Authorization`,
sets `allowCredentials(false)` (the API is token-based and uses no cookies) and caches the
preflight for 3600 seconds. Sessions are stateless: CSRF, form login, HTTP Basic and
Spring Security's own `/logout` filter are all disabled.

### Dev seeding

`DataInitializer` can create three demo accounts — `user` (`ROLE_USER`), `mod`
(`ROLE_USER`, `ROLE_MODERATOR`) and `admin` (`ROLE_USER`, `ROLE_ADMIN`) — all with
`user@example.com` / `mod@example.com` / `admin@example.com` as their e-mail addresses.

- Seeding is **disabled by default** (`APP_SEED_ENABLED=false`).
- When enabled, `APP_SEED_PASSWORD` must be set and at least 8 characters; otherwise
  seeding is skipped and a warning is logged. There is no hardcoded default password.
- Existing usernames are left untouched, so restarting does not recreate or reset them.

```bash
cd backend
APP_SEED_ENABLED=true APP_SEED_PASSWORD='local-dev-password' mvn -o spring-boot:run
```

## Frontend

React 19, TypeScript 5.9 (strict), Vite 7, React Router 7, Axios 1.23, Vitest 5 with
Testing Library and jsdom.

### Routes

| Path | Guard | Page |
| --- | --- | --- |
| `/` | public | `HomePage` — overview and links |
| `/login` | public | `LoginPage` — sign in, redirects to the originally requested path |
| `/register` | public | `RegisterPage` — create an account, then redirect to `/login` with a confirmation |
| `/profile` | any authenticated user | `ProfilePage` — shows `GET /api/user/me` |
| `/boards/user` | any authenticated user | `UserBoardPage` |
| `/boards/moderator` | `ROLE_MODERATOR` or `ROLE_ADMIN` | `ModeratorBoardPage` — `GET /api/moderator/panel` |
| `/boards/admin` | `ROLE_ADMIN` | `AdminBoardPage` — `GET /api/admin/panel` |

Any other path redirects to `/`. `ProtectedRoute` renders a loading state
("Checking your session…") while a stored session is validated on first mount, redirects
anonymous visitors to `/login` keeping the intended path in router state, and shows a
`403 — Access denied` panel when the signed-in user lacks a required role. Navigation links
for the moderator and admin boards are hidden from users who do not hold the role.
`BoardPage` also renders an explicit 403 panel when the API answers `403`, so a role removed
server-side after the token was issued is handled gracefully.

### API client and token handling

- `src/auth/tokenStorage.ts` keeps `react-jwt-auth.accessToken`,
  `react-jwt-auth.refreshToken` and `react-jwt-auth.user` in `localStorage`, and degrades
  silently when storage is unavailable.
- `src/api/client.ts` builds the Axios instance: every request to a non-auth endpoint gets
  `Authorization: Bearer <accessToken>`. The base URL is `/api`, which the Vite dev server
  proxies to `http://localhost:8080` (see `vite.config.ts`).
- A `401` on a protected endpoint triggers **one** refresh attempt. Concurrent `401`s share
  the same in-flight `POST /api/auth/refresh` call, so a single-use refresh token is never
  spent twice. The original request is retried once with the new access token.
- If the refresh fails (or there is no refresh token), the stored session is cleared and
  `AuthContext` drops the user, so `ProtectedRoute` sends the visitor to `/login`.
- `401`s from `/api/auth/signin`, `/api/auth/signup`, `/api/auth/refresh` and
  `/api/auth/logout` never trigger a refresh — a rejected sign-in or an already-revoked
  logout token must surface to the caller instead of looping.
- `AuthProvider` revalidates a stored session with `GET /api/user/me` once on mount.
- No frontend environment variable is required; `frontend/.env.example` documents this.

## Running locally

Prerequisites: JDK 21, Maven, and Node.js 20.19+ (or 22.12+) with npm, as required by Vite 7.

Backend (port 8080):

```bash
cd backend
mvn -o spring-boot:run
```

Frontend (port 5173, proxies `/api` to `http://localhost:8080`):

```bash
cd frontend
npm ci --offline --no-audit --no-fund
npm run dev
```

Then open <http://localhost:5173>, register an account at `/register` and sign in at
`/login`. Seeded demo accounts require `APP_SEED_ENABLED=true` plus `APP_SEED_PASSWORD`
(see [Dev seeding](#dev-seeding)).

Frontend scripts: `npm run dev`, `npm run build` (`tsc --noEmit && vite build`),
`npm run preview`, `npm run typecheck`, `npm test`.

## Testing

Both suites run offline.

```bash
cd backend  && mvn -o -B test
cd frontend && npm ci --offline --no-audit --no-fund && npm run build && npm test
```

### Backend — 39 tests, all passing

`mvn -o -B test` runs 5 test classes:

| Class | Tests | Covers |
| --- | --- | --- |
| `AuthControllerIntegrationTest` | 16 | signup `201` with a hashed password, client-supplied privileged roles ignored, duplicate username/email `409`, field validation `400`, signin `200`/`401` (wrong password and unknown user), refresh rotation and replay rejection `401`, chained rotation, unknown and expired refresh tokens `401`, logout revokes then later refresh fails, logout of unknown token `401`, refresh tokens stored only as SHA-256 hashes, access-token claims |
| `JwtUtilsTest` | 10 | valid parse, `sub`/`roles`/`iss`/`iat`/`exp`/`jti` claims, tampered token, token signed with another key, malformed token, expired token via the injectable `Clock`, issuer mismatch, unique `jti` per token, startup refusal with a too-short secret |
| `AuthorizationIntegrationTest` | 9 | protected endpoints require authentication, garbage/tampered/foreign-key/expired tokens `401`, user can read only `/api/user/me`, moderator reads the moderator panel but not the admin panel, admin reads both, a `roles` claim without the database role does not grant access, token for a deleted user `401` |
| `DataInitializerTest` | 3 | seeding disabled by default in the test profile, seeding skipped when the password is missing or too short, three demo accounts seeded with hashed passwords |
| `ApplicationTests` | 1 | Spring context loads |

### Frontend — 38 tests in 4 files, all passing

`npm test` runs Vitest (`vitest run`) in jsdom:

| File | Tests | Covers |
| --- | --- | --- |
| `src/api/client.test.ts` | 12 | bearer header attached, no token on auth endpoints, single refresh then one retry, concurrent `401`s share one refresh, failed refresh clears the session, no refresh without a stored refresh token, at most one retry, no refresh on `401` from auth or logout endpoints, `errorMessage` prefers the backend message, joins validation details or falls back |
| `src/App.test.tsx` | 9 | heading, public pages, redirect of anonymous visitors to `/login`, unknown routes to `/`, role-gated navigation for user / moderator / admin |
| `src/routing/ProtectedRoute.test.tsx` | 6 | anonymous redirect, authenticated pass-through, required-role pass, 403 panel, moderator on a moderator route, loading state during session validation |
| `src/pages/AuthPages.test.tsx` | 11 | signin lands on `/profile` with the session summary, rejected credentials show the backend message, redirect back to the originally requested page, registration then `/login` confirmation without tokens, duplicate username message, user board from `/api/user/me`, moderator board, plain user blocked from moderator and admin boards, `403` panel from the backend, no error on the user board |

## Security notes

- **`localStorage` is XSS-readable.** Tokens are kept in `localStorage` so a reload keeps
  the session and the app stays a pure SPA reference. Any script injected into the page can
  read them. The alternative is an HttpOnly, `Secure`, `SameSite` cookie for the refresh
  token, which is immune to script access but needs CSRF protection and a same-site
  deployment. For a production system prefer the cookie approach, or keep tokens in memory
  and in a hardened refresh endpoint; treat this repository as a reference, not a hardening
  baseline.
- **Secrets.** `APP_JWT_SECRET` in `application.yml` is a development placeholder. Generate
  a real key with `openssl rand -base64 32` and inject it from the environment. Never commit
  a populated `.env`; only the `.env.example` templates are tracked.
- **Passwords** are hashed with BCrypt and never returned by any endpoint.
- **Refresh tokens** are high-entropy random values stored only as SHA-256 hashes.
  Rotation plus family revocation detects replay of a used token.
- **Token validation** covers signature, algorithm (`HS256` only), issuer and expiry, and
  authorities are re-read from the database on every request.
- **Sign-in failures** return a generic `Invalid username or password` for both a wrong
  password and an unknown user, so the endpoint does not enumerate accounts.

## Legacy files

The original Create React App tutorial app that lived at the repository root
(`src/`, `public/`, `package.json`, `yarn.lock`, and the bezkoder tutorial text) has been
replaced by `backend/` and `frontend/`. Its PNG architecture diagrams are kept for history
only in `docs/legacy/`
(`react-jwt-authentication-flow.png`, `react-jwt-authentication-project-overview.png`) and
are **not** a description of the current implementation — use the
[Mermaid diagrams](#architecture) above.
