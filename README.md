# react-jwt-auth

A modern reference implementation of stateless JWT authentication and role-based
authorization: a **Spring Boot 3.5 / Java 21** REST API (`backend/`) and a **React 19 +
TypeScript + Vite 7** single-page application (`frontend/`).

It demonstrates the parts of a JWT setup that are usually got wrong:

- short-lived HS256 access tokens with `iss`/`iat`/`exp`/`jti` claims,
- opaque, hashed, rotating refresh tokens with **family revocation on replay**,
- refresh tokens that are never stored in plaintext and never replayed,
- an explicit, testable `Clock` so token expiry is deterministic under test,
- client-side form validation that runs before any HTTP request,
- a single shared refresh request for concurrent `401` responses.

## Table of contents

- [Architecture](#architecture)
- [Authentication flow](#authentication-flow)
- [Repository layout](#repository-layout)
- [Backend](#backend)
- [Frontend](#frontend)
- [Running locally](#running-locally)
- [Configuration](#configuration)
- [Form validation rules](#form-validation-rules)
- [Token storage and the XSS trade-off](#token-storage-and-the-xss-trade-off)
- [Tests](#tests)
- [License](#license)

## Architecture

```mermaid
flowchart TB
    subgraph Browser["Browser (React 19 SPA)"]
        UI["Pages & components<br/>/ , /login , /register , /profile<br/>/boards/user , /boards/moderator , /boards/admin"]
        Guard["ProtectedRoute<br/>(auth + role gate)"]
        Ctx["AuthContext<br/>(user, signin, signup, logout, hasRole)"]
        Store["tokenStorage<br/>localStorage: access + refresh token"]
        Http["Axios `http` instance<br/>request: Bearer header<br/>response: 401 → single-flight refresh, one retry"]
        RefreshClient["Axios `refreshClient`<br/>(no interceptors)"]
    end

    subgraph Server["Spring Boot 3.5.3 (Java 21)"]
        Filter["JwtAuthenticationFilter<br/>parse + validate Bearer token"]
        Sec["SecurityConfig<br/>stateless, CSRF off, CORS, URL rules"]
        AuthCtrl["AuthController<br/>/api/auth/signup · signin · refresh · logout"]
        PanelCtrl["PanelController<br/>/api/user/me<br/>/api/moderator/panel<br/>/api/admin/panel"]
        AuthSvc["AuthService"]
        JwtSvc["JwtService<br/>HS256, Clock-driven `exp`"]
        RefreshSvc["RefreshTokenService<br/>SHA-256 hash, rotation, family revocation"]
        Jpa["Spring Data JPA"]
    end

    DB[("H2 in-memory DB<br/>users · refresh_tokens")]

    UI --> Guard --> Ctx
    Ctx --> Http
    Ctx --> Store
    Http --> Store
    Http --> RefreshClient
    Http -->|"Authorization: Bearer ..."| Filter
    RefreshClient -->|"POST /api/auth/refresh"| AuthCtrl
    Filter --> Sec --> AuthCtrl
    Sec --> PanelCtrl
    AuthCtrl --> AuthSvc --> JwtSvc
    AuthCtrl --> AuthSvc --> RefreshSvc
    PanelCtrl --> Jpa
    AuthSvc --> Jpa
    RefreshSvc --> Jpa
    Jpa --> DB
```

Key properties of the delivered system:

- **Stateless**: no HTTP session; `SessionCreationPolicy.STATELESS`, HTTP Basic and form
  login are disabled, CSRF is disabled because no cookie is used for authentication.
- **One authorization matrix**, declared in
  `backend/src/main/java/com/reference/config/SecurityConfig.java`.
- **JSON everywhere**: authentication/authorization failures are answered with a JSON body
  by `JsonAuthHandlers` (401/403) or `GlobalExceptionHandler` (400/409/401).

## Authentication flow

```mermaid
sequenceDiagram
    autonumber
    participant U as User (React SPA)
    participant A as AuthController
    participant S as AuthService
    participant R as RefreshTokenService
    participant J as JwtService
    participant D as H2 (JPA)

    U->>A: POST /api/auth/signup {username, email, password}
    A->>S: signup()
    S->>D: existsByUsername / existsByEmail → 409 on conflict
    S->>D: save user (BCrypt hash, ROLE_USER only)
    A-->>U: 201 {id, username, email, roles:["ROLE_USER"]}

    U->>A: POST /api/auth/signin {username, password}
    A->>S: signin()
    S->>D: findByUsername
    S->>S: BCrypt matches? else 401 "Invalid username or password"
    S->>J: generateAccessToken(user) → HS256 {sub, roles, iss, iat, exp, jti}
    S->>R: createForNewFamily(user) → 256-bit random token, SHA-256 stored, new family id
    A-->>U: 200 {accessToken, refreshToken, tokenType:"Bearer", expiresIn, user}

    U->>A: GET /api/user/me  (Authorization: Bearer <access>)
    Note over A,J: JwtAuthenticationFilter validates signature, HS256, iss and exp (Clock)
    A-->>U: 200 {id, username, email, roles}

    U->>A: POST /api/auth/refresh {refreshToken}
    A->>R: rotate(rawToken)
    R->>D: findByTokenHash(SHA-256(raw))
    alt active token
        R->>D: issue new token in the same family, revoke + link the presented one
        A-->>U: 200 {new accessToken, new refreshToken, ...}
    else unknown / expired / already revoked or replaced
        R->>D: revoke the whole family (replay ⇒ assumed theft)
        A-->>U: 401 "Invalid refresh token"
    end

    U->>A: POST /api/auth/logout {refreshToken}
    A->>R: revokeActive(rawToken)
    A-->>U: 204 (empty body) — or 401 if the token is unknown/revoked/expired
```

Expired access tokens are rejected with `401` by the JWT filter; the React client reacts by
calling `POST /api/auth/refresh` **once** with a shared in-flight promise and replays the
original request. If the refresh fails, the stored tokens are cleared and the UI returns to
the anonymous state.

## Repository layout

```
backend/                     Spring Boot 3.5.3 API (Java 21, Maven)
  src/main/java/com/reference/
    config/      SecurityConfig, JwtProperties, ClockConfig
    controller/  AuthController, PanelController
    domain/      User, Role, RefreshToken
    dto/         SignupRequest, SigninRequest, RefreshTokenRequest, AuthResponse, UserDto
    exception/   ApiException hierarchy + GlobalExceptionHandler
    repository/  UserRepository, RefreshTokenRepository
    security/    JwtService, JwtAuthenticationFilter, JsonAuthHandlers
    service/     AuthService, RefreshTokenService
  src/main/resources/application.yml
  src/test/java/com/reference/  JUnit 5 + MockMvc integration and unit tests
  .env.example                 placeholder-only environment template
frontend/                    React 19 + TypeScript + Vite 7 SPA
  src/api/          http.ts (instances + interceptors), authApi.ts (endpoint wrappers)
  src/auth/         AuthContext.tsx, tokenStorage.ts
  src/components/   Layout.tsx, Navbar.tsx, ProtectedRoute.tsx
  src/pages/        HomePage, LoginPage, RegisterPage, ProfilePage,
                    UserBoardPage, ModeratorBoardPage, AdminBoardPage
  src/types/        auth.ts
  src/validation/   authValidation.ts
  src/*.test.ts(x)  Vitest + Testing Library tests
  vite.config.ts    dev proxy /api → http://localhost:8080, Vitest jsdom config
docs/                        historical screenshots of the original tutorial project (not the architecture diagram)
```

## Backend

### Endpoints

| Method | Path | Access | Success | Errors |
| --- | --- | --- | --- | --- |
| `POST` | `/api/auth/signup` | public | `201` `{id, username, email, roles}` | `400` validation, `409` duplicate username/email |
| `POST` | `/api/auth/signin` | public | `200` `{accessToken, refreshToken, tokenType, expiresIn, user}` | `400` validation, `401` invalid credentials |
| `POST` | `/api/auth/refresh` | public | `200` new token pair | `401` invalid/expired/reused refresh token |
| `POST` | `/api/auth/logout` | public | `204` (empty body) | `401` unknown, already revoked, expired or missing refresh token |
| `GET` | `/api/user/me` | authenticated | `200` `{id, username, email, roles}` | `401` |
| `GET` | `/api/moderator/panel` | `ROLE_MODERATOR` or `ROLE_ADMIN` | `200` `{message, username}` | `401`, `403` |
| `GET` | `/api/admin/panel` | `ROLE_ADMIN` | `200` `{message, username}` | `401`, `403` |

Notes:

- `tokenType` is `"Bearer"` and `expiresIn` is the access-token lifetime in seconds
  (`900` by default).
- **Signup always assigns `ROLE_USER` only.** Any `roles` field in the request body is
  ignored. There is no seeding of users or roles: create an account through
  `/api/auth/signup` (or the UI) and adjust roles in the database if you need a moderator or
  admin account.
- **Logout is intentionally not idempotent.** An active refresh token yields `204`; a
  missing, blank, unknown, expired, already revoked or already rotated token yields `401`.
  The endpoint only needs the refresh token, so it keeps working when the access token has
  already expired.
- **Refresh rotation** revokes the presented token and issues its replacement in the same
  family. Presenting a revoked or already replaced token again is treated as replay: the
  **entire family** is revoked (that revocation is committed even though the response is
  `401`) and the previously issued replacement stops working too.
- Only the SHA-256 hash of a refresh token is persisted; the raw value exists in the
  response and in the client only. Refresh tokens are 256 bits of `SecureRandom` output
  encoded as Base64URL.
- `signin` returns the same `401` message ("Invalid username or password") for an unknown
  user and for a wrong password.

### JSON error body

`GlobalExceptionHandler` and `JsonAuthHandlers` share one shape:

```json
{
  "timestamp": "2025-01-01T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "fieldErrors": { "password": "Password must be between 8 and 128 characters" },
  "path": "/api/auth/signup"
}
```

`fieldErrors` is present only for bean-validation failures; the security handlers
(`401`/`403`) emit the same object without `fieldErrors`.

### Access tokens

- Algorithm `HS256` (JJWT 0.12.6). Tokens with any other algorithm are rejected.
- Claims: `sub` (username), `roles` (array of `ROLE_*` strings), `iss`, `iat`, `exp`, `jti`
  (random UUID per token).
- Validation checks signature, algorithm, issuer and expiry. Every time value comes from the
  injected `java.time.Clock` bean, which is replaced by a mutable clock in tests.
- `APP_JWT_SECRET` must be at least **32 bytes** of UTF-8; startup fails fast with an
  `IllegalStateException` when it is missing or too short.

### Backend tests

```
cd backend
mvn -o -B test     # or: mvn -B test with network access
```

JUnit 5 + MockMvc, using a per-test in-memory H2 database and a mutable clock
(`support/MutableClock`, `support/TestClockConfig`, `support/AbstractIntegrationTest`).
Covered by:

- `ApplicationTests` — context loads.
- `JwtServiceTest` — fail-fast on missing/short secret, issued claims, unique `jti`,
  expiry driven by the injected clock, wrong secret, malformed/wrong-issuer tokens, wrong
  algorithm, configuration accessors/defaults.
- `AuthControllerIntegrationTest` — signup success/roles-ignored/duplicates/validation,
  signin success and indistinguishable failures, refresh rotation, replay-driven family
  revocation, refresh rejections, logout success/rejections/expired-access-token case.
- `SecurityAndJwtIntegrationTest` — `/api/user/me`, the full role matrix, panel payloads,
  missing token, invalid tokens, access-token expiry, non-Bearer schemes ignored.

## Frontend

### Routes

| Route | Access | Page |
| --- | --- | --- |
| `/` | public | landing page with links to login/register |
| `/login` | public | sign in form |
| `/register` | public | registration form |
| `/profile` | authenticated | profile from `GET /api/user/me` |
| `/boards/user` | authenticated | user board |
| `/boards/moderator` | `ROLE_MODERATOR` or `ROLE_ADMIN` | moderator board |
| `/boards/admin` | `ROLE_ADMIN` | admin board |
| `*` | public | 404 page |

`ProtectedRoute` redirects unauthenticated visitors to `/login` (keeping the attempted path
in router state) and renders a `403 — Forbidden` panel for authenticated users without the
required role.

### Client-side behaviour

- **Session restore**: on first mount, if either token is stored, the profile is re-fetched
  with `GET /api/user/me`; if that fails the tokens are cleared.
- **Bearer header**: an Axios request interceptor adds `Authorization: Bearer <access>`
  to non-auth requests. `/auth/signin`, `/auth/signup`, `/auth/refresh` and `/auth/logout`
  never send the header.
- **Single-flight refresh**: concurrent `401` responses share one `refreshPromise`, so the
  same refresh token is never submitted twice. Each failed request is retried at most once
  (`_retry` marker). Auth endpoints themselves never trigger a refresh. When the refresh
  fails, tokens are cleared and a `rjwt:session-expired` window event resets the auth state.
- **Logout**: the refresh token is revoked through `POST /api/auth/logout`; local tokens are
  cleared in a `finally` block so a `401` from the server still signs the user out.
- **Accessibility**: inline errors are wired with `aria-invalid` and `aria-describedby`.

### Frontend tests

```
cd frontend
npm ci --offline --no-audit --no-fund   # or: npm ci with network access
npm run build                           # tsc --noEmit && vite build
npm test                                # vitest run
```

- `src/validation/authValidation.test.ts` — unit tests of the validation rules.
- `src/pages/FormValidation.test.tsx` — invalid and mismatched input renders inline errors
  and makes **no** HTTP request; valid input posts the payload; backend errors are surfaced.
- `src/api/http.test.ts` — bearer header, single shared refresh for concurrent `401`s,
  one-retry limit, no refresh without a stored refresh token.
- `src/App.test.tsx` — landing page, redirects from protected routes, role gating
  (`403` for a `ROLE_USER`), admin access, logout, refresh-and-replay, session expiry, and no
  refresh for auth endpoints.

## Running locally

Requirements: JDK 21 and Maven; Node.js 20+ and npm. No network is needed when the Maven and
npm caches are already populated (`mvn -o`, `npm ci --offline`).

```bash
# 1. Backend on http://localhost:8080
cd backend
export APP_JWT_SECRET="$(openssl rand -base64 48)"   # at least 32 bytes, required
mvn -B spring-boot:run

# 2. Frontend on http://localhost:5173 (in a second terminal)
cd frontend
npm ci --offline --no-audit --no-fund
npm run dev        # Vite dev server; /api is proxied to http://localhost:8080
```

`frontend/vite.config.ts` proxies `/api` to `http://localhost:8080`, so the browser only
talks to the Vite origin during development. If you serve the built frontend (`npm run
build`, `npm run preview`) from another origin, add that origin to
`APP_CORS_ALLOWED_ORIGINS` (for example `http://localhost:4173`).

There is no development seeding: open `/register`, create an account (it receives
`ROLE_USER`), and assign higher roles directly in the database if you want to exercise the
role-protected pages.

## Configuration

All backend settings are read from environment variables with defaults in
`backend/src/main/resources/application.yml`. `backend/.env.example` is a
placeholder-only template (copy it to `.env`, which is git-ignored; never commit real
secrets).

| Variable | Default | Purpose |
| --- | --- | --- |
| `APP_JWT_SECRET` | *(none — required)* | HS256 signing secret, ≥32 bytes of UTF-8. Startup fails fast if missing or short. |
| `APP_JWT_ISSUER` | `react-jwt-auth` | Value of the `iss` claim, required on validation. |
| `APP_JWT_ACCESS_TTL` | `15m` | Access-token lifetime. |
| `APP_JWT_REFRESH_TTL` | `7d` | Refresh-token lifetime. |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated allowed browser origins. Credentials are disabled. |
| `APP_PORT` | `8080` | HTTP port. |
| `APP_DATASOURCE_URL` | `jdbc:h2:mem:jwtauth;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE` | JDBC URL. |
| `APP_DATASOURCE_DRIVER` | `org.h2.Driver` | JDBC driver class. |
| `APP_DATASOURCE_USERNAME` | `sa` | Datasource user. |
| `APP_DATASOURCE_PASSWORD` | *(empty)* | Datasource password. |
| `APP_JPA_DDL_AUTO` | `update` | Hibernate schema mode. |

The frontend has no build-time environment variables; its only configurable item is the
dev proxy in `frontend/vite.config.ts`.

## Form validation rules

Validation is explicit JavaScript that runs in `onSubmit` **before** any HTTP request.
Both forms use `noValidate` so the browser's native validation bubbles cannot fire first;
every message is rendered inline next to its field.

| Field | Rules (frontend) | Matching backend constraint |
| --- | --- | --- |
| username | required, trimmed, 3–50 characters | `@NotBlank`, `@Size(min = 3, max = 50)` |
| email | required, trimmed, valid `local@domain.tld` shape, ≤255 characters | `@NotBlank`, `@Email`, `@Size(max = 255)` |
| password (signup) | required, 8–128 characters | `@NotBlank`, `@Size(min = 8, max = 128)` |
| password (signin) | required | `@NotBlank` |
| repeat password (signup) | required and must equal the password | client-only check (the API receives only `password`) |

When validation fails, the form renders inline errors and returns without calling the API.
Backend errors (for example `409` "Username is already taken" or `401` "Invalid username or
password") are displayed in the form's alert area.

## Token storage and the XSS trade-off

The SPA stores the access and refresh tokens in `localStorage` under the keys
`rjwt.accessToken` and `rjwt.refreshToken` (`frontend/src/auth/tokenStorage.ts`). Only the
two token strings are stored; the user profile is always re-fetched from `GET /api/user/me`.

**Trade-off.** `localStorage` is readable by any script running on the origin, so a
successful XSS vulnerability can exfiltrate both tokens. The alternative — `HttpOnly`,
`Secure`, `SameSite` cookies — protects tokens from script reads but introduces CSRF
handling and forces the API to depend on cookie transport. This project chooses
`localStorage` because the API is token-based and origin-agnostic, and mitigates the risk
with short-lived access tokens (15 minutes by default), server-side refresh-token rotation,
and family revocation on replay so a stolen/refreshed token pair cannot be reused
silently. If your threat model makes XSS likely, move the refresh token to an `HttpOnly`
cookie and add CSRF protection.

Other storage notes:

- All `localStorage` access is wrapped in `try/catch` (private mode, quota errors) and
  degrades to an anonymous session.
- Tokens are cleared on logout and whenever a refresh fails.

## Tests

| Command | Result |
| --- | --- |
| `cd backend && mvn -o -B test` | 4 test classes, 31 tests |
| `cd frontend && npm ci --offline --no-audit --no-fund && npm run build && npm test` | 4 test files, 32 tests |

Backend test classes: `ApplicationTests` (1), `JwtServiceTest` (10),
`AuthControllerIntegrationTest` (13), `SecurityAndJwtIntegrationTest` (7).

Frontend test files: `src/App.test.tsx`, `src/api/http.test.ts`,
`src/pages/FormValidation.test.tsx`, `src/validation/authValidation.test.ts`.

`.github/workflows/ci.yml` runs the backend tests in `backend/` and
`npm ci && npm run build && npm test` in `frontend/`.

## Historical files

`docs/react-jwt-authentication-flow.png` and
`docs/react-jwt-authentication-project-overview.png` are screenshots from the original
tutorial project this repository was rewritten from. They are kept for reference only and
describe the legacy codebase — **the Mermaid diagrams above are the architecture of the
delivered implementation.**

## License

Released under the [MIT License](LICENSE).
