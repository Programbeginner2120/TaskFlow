# TaskFlow

A full-stack task management application built with Spring Boot and Angular.

> **Product information** — purpose, feature plans, roadmap, and business requirements are maintained in the [`product-information/`](product-information/) directory.

---

## Table of Contents

- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Getting Started](#getting-started)
  - [Prerequisites](#prerequisites)
  - [Environment Variables](#environment-variables)
  - [Running Locally (Docker)](#running-locally-docker)
  - [Running for QA (Docker)](#running-for-qa-docker)
  - [Running for Production (Docker)](#running-for-production-docker)
- [Backend](#backend)
  - [Architecture](#architecture)
  - [REST API](#rest-api)
  - [Security](#security)
  - [MCP Server & OAuth](#mcp-server--oauth)
  - [Database](#database)
  - [Configuration Profiles](#configuration-profiles)
- [Frontend](#frontend)
  - [Architecture](#architecture-1)
  - [Services](#services)
  - [Routing & Guards](#routing--guards)
  - [Build Configurations](#build-configurations)
- [Infrastructure](#infrastructure)
  - [Docker Services](#docker-services)
  - [Nginx](#nginx)

---

## Tech Stack

| Layer | Technology |
|---|---|
| **Backend** | Java 25, Spring Boot 4.1.2, Spring Security (JWT + refresh tokens, OAuth 2.1 authorization server), MyBatis, Liquibase |
| **AI access** | MCP server (Spring AI 2.0, Streamable HTTP) for Claude and other MCP clients |
| **Database** | PostgreSQL 17 |
| **Frontend** | Angular 21.2 (standalone, zoneless), TypeScript ~5.9, SCSS, RxJS |
| **Build** | Gradle (backend), npm 11 (frontend) |
| **Containerisation** | Docker, Docker Compose |
| **Reverse proxy** | Nginx (production/QA) |

---

## Project Structure

```
TaskFlow/
├── backend/                  # Spring Boot application
│   └── src/main/java/com/killeen/taskflow/
│       ├── components/
│       │   ├── user/         # Auth controller, service, repository, models
│       │   ├── email/        # Email & token service, repository, models
│       │   ├── refreshtoken/ # Refresh token service, repository, scheduler
│       │   ├── task/         # Task & subtask controller, service, repository, models
│       │   ├── tasklist/     # Task list controller, service, repository, models
│       │   ├── tasklisttemplate/ # Task list template controller, service, repository, scheduler
│       │   ├── analytics/    # Dashboard analytics controller, service, models
│       │   └── mcp/          # MCP server config and tools (mirror the REST controllers)
│       ├── config/           # Security, JWT, encryption, CORS, retry, data seeding
│       │   └── oauth/        # OAuth 2.1 authorization server for MCP clients
│       ├── db/               # MyBatis-generated mappers & DB models
│       ├── exception/        # Global exception handler & error response
│       └── util/             # AuthUtils, HashUtils
├── frontend/                 # Angular application
│   └── src/app/
│       ├── components/       # UI components (auth, calendar, charts, dashboard, tasks, etc.)
│       ├── pages/            # Page-level route components (auth, landing-page)
│       ├── services/         # Auth, theme, platform, task, task-list, template, analytics services
│       ├── guards/           # Auth route guard
│       ├── interceptors/     # URL prefix & Bearer token interceptors
│       ├── interfaces/       # Shared TypeScript interfaces
│       ├── mappers/          # API response → domain model mappers
│       ├── shared/           # Reusable UI components and styles
│       └── utils/            # Date, JWT, and rrule utility functions
├── agent-reports/            # AI agent audit reports (ACID, test coverage)
├── scripts/                  # Python utility scripts
├── product-information/      # Product docs: purpose, plans, roadmap, requirements
├── docker-compose.yml        # Base / production Compose file
├── docker-compose.local.yml  # Local development override
├── docker-compose.qa.yml     # QA environment override
└── env.example               # Required & optional environment variables
```

---

## Getting Started

### Prerequisites

- [Docker](https://www.docker.com/) and Docker Compose v2

### Environment Variables

Copy `env.example` to `.env` and fill in the required values:

```bash
cp env.example .env
```

| Variable | Required | Default | Description |
|---|---|---|---|
| `POSTGRES_PASSWORD` | Yes | — | PostgreSQL password |
| `JWT_SECRET` | Yes | — | HS256 signing secret (min 32 chars) |
| `ENCRYPTION_PASSWORD` | Yes | — | Secret used to derive the AES-256-GCM key for task data |
| `ENCRYPTION_SALT` | Yes | — | 8-byte hex salt for the key derivation (`openssl rand -hex 8`) |
| `OAUTH_JWK_PRIVATE_KEY` | Yes | — | RSA private key (PKCS#8 PEM) that signs OAuth access tokens for MCP clients. Generate with `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048`. Keep it stable: changing it signs every connected AI client out |
| `APP_ISSUER_URL` | Prod | `http://localhost:8080` (`https://taskflow.com` in Compose) | Public origin of the OAuth issuer / MCP endpoint, no trailing slash. Must exactly match the URL clients use |
| `OAUTH_JWK_KEY_ID` | No | `taskflow-1` | Key id published with the signing key |
| `MAIL_USERNAME` | QA/Prod | — | SMTP username |
| `MAIL_PASSWORD` | QA/Prod | — | SMTP password |
| `POSTGRES_DB` | No | `taskflow` | Database name |
| `POSTGRES_USER` | No | `taskflow` | Database user |
| `MAIL_HOST` | No | `smtp.gmail.com` | SMTP host |
| `MAIL_PORT` | No | `587` | SMTP port |
| `MAIL_FROM` | No | `noreply@taskflow.com` | Sender address |
| `APP_BASE_URL` | No | Profile-dependent | Base URL used in emails |

### Running Locally (Docker)

Starts the backend with Spring DevTools and the Angular dev server with live reload. Source directories are volume-mounted so changes are reflected without rebuilding.

```bash
docker compose -f docker-compose.yml -f docker-compose.local.yml up --build
```

| Service | URL |
|---|---|
| Frontend (Angular dev server) | http://localhost:4200 |
| Backend API | http://localhost:8080 |

### Running for QA (Docker)

Builds an optimised Angular bundle with the `qa` configuration and starts the backend with the `qa` Spring profile.

```bash
docker compose -f docker-compose.yml -f docker-compose.qa.yml up --build
```

### Running for Production (Docker)

```bash
docker compose up --build
```

---

## Backend

### Architecture

The backend follows a component-based layered architecture under `com.killeen.taskflow`:

```
components/
  user/             → AuthController, UserService, UserRepository
  email/            → EmailService (with @Retryable), EmailTokenService, EmailTokenRepository
  refreshtoken/     → RefreshTokenService, RefreshTokenRepository, expiry scheduler
  task/             → TaskController, TaskService, TaskRepository (tasks + subtasks)
  tasklist/         → TaskListController, TaskListService, TaskListRepository
  tasklisttemplate/ → TaskListTemplateController, TaskListTemplateService, generation scheduler
  analytics/        → DashboardAnalyticsController, DashboardAnalyticsService
  mcp/              → McpServerConfig, AuthenticatedToolCallback, *McpTools (one per domain)
config/             → SecurityConfig, JwtService, JwtAuthenticationFilter, EncryptionService,
                      WebConfig, RetryConfig, DataSeeder
  oauth/            → AuthorizationServerConfig, McpClientRegistrationConverter,
                      TaskFlowUserDetailsService, OAuthLoginController, OAuthGrantRevocationService
db/                 → MyBatis-generated mappers and DB models
exception/          → GlobalExceptionHandler (@RestControllerAdvice), ErrorResponse
util/               → AuthUtils, HashUtils
```

**MyBatis** handles all SQL interactions. Generated mappers are produced by the `mybatisGenerator` Gradle task from `mybatis-generator-config.xml`. Custom mapper XML files live alongside the generated ones under `src/main/resources/db/mapper/`.

**Liquibase** manages schema migrations via `src/main/resources/db/liquibase.xml`.

### REST API

Every endpoint requires a valid JWT Bearer token unless marked Public.

#### Auth (`/auth`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/auth/register` | Public | Register a new user; sends a verification email |
| `POST` | `/auth/login` | Public | Authenticate; returns JWT + refresh token |
| `POST` | `/auth/refresh` | Public | Rotate a refresh token; returns new JWT + refresh token |
| `POST` | `/auth/logout` | Public | Revoke a single refresh token |
| `DELETE` | `/auth/sessions` | JWT | Revoke all refresh tokens and connected AI clients (OAuth grants) for the authenticated user |
| `GET` | `/auth/me` | JWT | Return the authenticated user's profile |
| `POST` | `/auth/verify-email?token=` | Public | Verify email address via token |
| `POST` | `/auth/resend-verification` | Public | Resend the email verification link |
| `POST` | `/auth/forgot-password` | Public | Send a password-reset email |
| `POST` | `/auth/reset-password` | Public | Reset password via token; also revokes all sessions and connected AI clients |

#### Task Lists (`/task-lists`)

| Method | Path | Description |
|---|---|---|
| `GET` | `/task-lists` | Get all task lists for the authenticated user |
| `POST` | `/task-lists` | Create a task list |
| `PUT` | `/task-lists/{id}` | Update a task list |
| `DELETE` | `/task-lists/{id}` | Delete a task list |

#### Tasks (`/tasks`)

| Method | Path | Description |
|---|---|---|
| `GET` | `/tasks` | Get all tasks (with embedded subtasks) for the authenticated user |
| `POST` | `/tasks` | Create a task |
| `PUT` | `/tasks/{id}` | Update a task |
| `DELETE` | `/tasks/{id}` | Delete a task |
| `POST` | `/tasks/{taskId}/subtasks` | Add a subtask |
| `PUT` | `/tasks/{taskId}/subtasks/{id}` | Update a subtask |
| `DELETE` | `/tasks/{taskId}/subtasks/{id}` | Delete a subtask |

#### Task List Templates (`/task-list-templates`)

| Method | Path | Description |
|---|---|---|
| `GET` | `/task-list-templates` | Get all templates for the authenticated user |
| `POST` | `/task-list-templates` | Create a template with nested task templates |
| `PUT` | `/task-list-templates/{id}` | Update a template |
| `DELETE` | `/task-list-templates/{id}` | Delete a template and all its children |

#### Dashboard Analytics (`/dashboard-analytics`)

| Method | Path | Description |
|---|---|---|
| `POST` | `/dashboard-analytics` | Retrieve aggregated analytics data for the given date range |

### Security

- **JWT** — short-lived access tokens (HS256, 24-hour expiry).
- **Refresh tokens** — long-lived tokens stored using a selector/validator split. Only the SHA-256 hash of the validator is persisted; the raw token is never stored. A scheduled job purges expired tokens.
- **Password hashing** — BCrypt.
- **Data encryption** — task and task list field values are encrypted at rest using AES via `EncryptionService`.
- **Email tokens** — raw UUID issued to the user; SHA-256 hash stored in the database. Verification tokens expire after 24 hours; password-reset tokens after 1 hour.
- **Email sending** — annotated with `@Retryable` (up to 3 attempts, exponential backoff starting at 2 s) to handle transient SMTP failures.
- **CORS** — configured via `app.cors.allowed-origins` in the application YAML (profile-specific).

#### Exception → HTTP Status Mapping

| Exception | Status |
|---|---|
| `UserAlreadyExistsException` | 409 Conflict |
| `InvalidCredentialsException` | 401 Unauthorized |
| `UserNotFoundException` | 404 Not Found |
| `EmailNotVerifiedException` | 403 Forbidden |
| `InvalidEmailTokenException` | 400 Bad Request |
| `InvalidRruleException` | 400 Bad Request |
| `TaskListNotFoundException` | 404 Not Found |
| `TaskNotFoundException` | 404 Not Found |
| `SubtaskNotFoundException` | 404 Not Found |
| `InvalidRefreshTokenException`, `RefreshTokenNotFoundException` | 401 Unauthorized |
| `EncryptionException` | 500 Internal Server Error |
| Validation failure | 400 Bad Request |
| Any other exception (including `TaskListTemplateNotFoundException`) | 500 Internal Server Error |

### MCP Server & OAuth

TaskFlow exposes a [Model Context Protocol](https://modelcontextprotocol.io) server at `/mcp`, so an AI client such as Claude can read and manage a user's tasks after the user signs in and approves access.

#### Connecting Claude

- **Claude app (web, desktop, mobile):** Settings → Connectors → *Add custom connector* → `https://<your-domain>/mcp`. Claude opens a TaskFlow sign-in page, then a consent page; approve it and the connector is ready. A connector added on the web also works on mobile.
- **Claude Code:** `claude mcp add --transport http taskflow https://<your-domain>/mcp`, then run `/mcp` inside Claude Code to sign in.

The server must be reachable on a public HTTPS origin, because the Claude app connects from Anthropic's cloud rather than your machine. For local testing, put a tunnel (e.g. Cloudflare Tunnel or ngrok) in front of the backend and set `APP_ISSUER_URL` to the tunnel URL.

#### Tools

| Tool | Scope | Description |
|---|---|---|
| `list_tasks` | read | All tasks with subtasks |
| `create_task` | write | Create a task, optionally in a list with a due date |
| `update_task` | write | Change a task; only the fields passed change (e.g. just `completed: true`) |
| `delete_task` | write | Delete a task |
| `create_subtask` / `update_subtask` / `delete_subtask` | write | Manage subtasks; `update_subtask` changes only the fields passed |
| `list_task_lists` | read | All task lists |
| `create_task_list` / `update_task_list` / `delete_task_list` | write | Manage task lists; deleting a list deletes its tasks |
| `list_templates` | read | Recurring task list templates |
| `create_template` / `update_template` / `delete_template` | write | Manage templates |
| `get_dashboard_analytics` | read | Same statistics as the dashboard |

Auth endpoints (login, password reset, sessions) are deliberately not exposed as tools. Through MCP, an omitted field means "keep the current value", so tools can't clear a field (e.g. remove a due date).

#### How it works

- **OAuth 2.1 authorization server** (Spring Authorization Server) inside the backend: authorization code + PKCE, sign-in at `/oauth2/login` against the existing `users` table (unverified emails can't sign in), and a consent page that is always shown before a client gets access.
- **Dynamic client registration** at `/oauth2/register` is open, because MCP clients register themselves. `McpClientRegistrationConverter` restricts what any registration gets: redirect URIs must be in `app.oauth.allowed-redirect-uris` (Claude's callbacks) or loopback (`http://localhost`, `127.0.0.1`), grants are limited to authorization code + refresh token, and scopes are always `tasks:read` + `tasks:write`.
- **Scopes:** `tasks:read` for the list/get tools, `tasks:write` for everything that changes data. A user can approve read-only access on the consent page.
- **Tokens:** RS256 JWTs signed with `OAUTH_JWK_PRIVATE_KEY`, audience-bound to `/mcp`, `sub` = TaskFlow user id. Access tokens last 1 hour; refresh tokens last 30 days and are replaced on every use. Clients that register without a secret (e.g. Claude Code) get no refresh token and re-authenticate when the access token expires.
- **Discovery:** an unauthenticated call to `/mcp` returns `401` with a `WWW-Authenticate` header pointing at `/.well-known/oauth-protected-resource`, which points at `/.well-known/oauth-authorization-server`.
- **Separation:** OAuth tokens only work on `/mcp`, and the app's own JWTs don't work there. Registered clients, grants and consents are stored in the `oauth2_*` tables, so connections survive restarts.
- **Revocation:** `DELETE /auth/sessions` and a password reset delete the user's OAuth grants, so connected AI clients lose their refresh tokens. Access tokens already issued stay valid until they expire (at most 1 hour). Consents are kept, so reconnecting skips the consent page but still requires signing in.
- **Tools run as the caller:** the MCP SDK runs tools on worker threads, so `McpServerConfig` captures the caller's authentication on the request thread and `AuthenticatedToolCallback` restores it while each tool runs. Tools therefore use `AuthUtils` and the same services as the REST controllers. Errors reach the client with the same messages the REST API uses; unexpected errors return a generic message and are logged.

### Database

#### Schema (managed by Liquibase)

**`users`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `email` | `VARCHAR` | Unique, not null |
| `password_hash` | `VARCHAR` | BCrypt hash |
| `display_name` | `VARCHAR` | |
| `email_verified` | `BOOLEAN` | Default `false` |
| `created_at` / `updated_at` | `TIMESTAMP` | |

**`email_tokens`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `user_id` | `BIGINT` | FK → `users(id)` ON DELETE CASCADE |
| `token` | `VARCHAR(64)` | SHA-256 hash, unique |
| `token_type` | `email_token_type` | `VERIFY_EMAIL` or `RESET_PASSWORD` |
| `created_at` / `expires_at` / `used_at` | `TIMESTAMP` | |

**`refresh_tokens`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `user_id` | `BIGINT` | FK → `users(id)` ON DELETE CASCADE |
| `selector` | `VARCHAR` | Lookup key (16 random bytes, hex-encoded) |
| `validator_hash` | `VARCHAR` | SHA-256 hash of the validator portion |
| `created_at` / `expires_at` | `TIMESTAMP` | |

**`task_lists`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `user_id` | `BIGINT` | FK → `users(id)` ON DELETE CASCADE |
| `name` | `VARCHAR` | Encrypted |
| `color` | `VARCHAR` | |
| `created_at` / `updated_at` | `TIMESTAMP` | |

**`tasks`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `user_id` | `BIGINT` | FK → `users(id)` ON DELETE CASCADE |
| `list_id` | `BIGINT` | FK → `task_lists(id)` ON DELETE SET NULL |
| `title` | `VARCHAR` | Encrypted |
| `notes` | `TEXT` | Encrypted |
| `completed` | `BOOLEAN` | Default `false` |
| `due_date` | `TIMESTAMP` | UTC |
| `position` | `INTEGER` | Sort order within the list |
| `created_at` / `updated_at` | `TIMESTAMP` | |

**`subtasks`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `task_id` | `BIGINT` | FK → `tasks(id)` ON DELETE CASCADE |
| `title` | `VARCHAR` | Encrypted |
| `completed` | `BOOLEAN` | Default `false` |
| `created_at` / `updated_at` | `TIMESTAMP` | |

**`task_list_templates`**
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL` | Primary key |
| `user_id` | `BIGINT` | FK → `users(id)` ON DELETE CASCADE |
| `name` | `VARCHAR` | Encrypted |
| `color` | `VARCHAR` | |
| `rrule` | `VARCHAR` | iCalendar RRULE string |
| `timezone` | `VARCHAR` | IANA timezone identifier |
| `generation_title` | `VARCHAR` | Title pattern for generated task lists |
| `next_generate` | `TIMESTAMP` | UTC timestamp of next scheduled generation |
| `created_at` / `updated_at` | `TIMESTAMP` | |

**`task_templates`** and **`subtask_templates`** mirror the task/subtask structure but belong to a template instead of a live task list.

### Configuration Profiles

| Profile | Activated by | Notable behaviour |
|---|---|---|
| *(default)* | Always | Base config; datasource points to `localhost:5432` |
| `local` | `docker-compose.local.yml` | Datasource uses Docker service name `db`; Spring DevTools enabled |
| `qa` | `docker-compose.qa.yml` | Actuator exposes `health` + `info`; `com.killeen` logged at INFO |
| `prod` | `docker-compose.yml` | Actuator exposes `health` only; root logged at WARN |

---

## Frontend

### Architecture

Built with Angular 21.2 using **standalone components** and **zoneless change detection** (`provideZonelessChangeDetection()`). State is managed with Angular signals.

On startup, `provideAppInitializer` calls `AuthService.loadCurrentUser()` to hydrate authentication state from the stored JWT before the first route is rendered.

HTTP requests are processed by two functional interceptors (applied in order):
1. **`UrlInterceptor`** — prepends `environment.api_url` to every request.
2. **`AuthInterceptor`** — attaches `Authorization: Bearer <token>`; handles 401 responses by attempting a refresh token rotation and retrying the request, falling back to logout if the refresh fails.

### Services

| Service | Responsibility |
|---|---|
| `AuthService` | JWT + refresh token storage (`localStorage`), all auth API calls, `isAuthenticated` computed signal |
| `ThemeService` | `light`/`dark` theme preference persisted in `localStorage`; respects `prefers-color-scheme`; applies `data-theme` attribute via Angular `effect()` |
| `PlatformService` | Responsive breakpoint signals (`phone`, `tablet`, `laptop`, `desktop`) and computed helpers (`isMobile`, `isLargeScreen`) via `matchMedia` |
| `TaskService` | HTTP calls for tasks and subtasks (`/tasks`) |
| `TaskListService` | HTTP calls for task lists (`/task-lists`) |
| `TaskListTemplateService` | HTTP calls for task list templates (`/task-list-templates`) |
| `TaskStateService` | Client-side signal-based task state (CRUD, ordering) |
| `TaskListStateService` | Client-side signal-based task list state |
| `TaskListTemplateStateService` | Client-side signal-based template state |
| `DashboardAnalyticsService` | HTTP calls for dashboard analytics (`/dashboard-analytics`) |

### Routing & Guards

| Path | Component | Notes |
|---|---|---|
| `/` | — | Redirects to `/login` |
| `/login` | `AuthComponent` | Lazy-loaded; hosts LOGIN / REGISTER / FORGOT_PASSWORD modes |
| `/verify-email` | `VerifyEmailComponent` | Lazy-loaded |
| `/reset-password` | `ResetPasswordComponent` | Lazy-loaded |
| `/landing-page` | `LandingPageComponent` | Lazy-loaded; protected by `authGuard` |

`authGuard` (`CanActivateFn`) protects authenticated routes and redirects unauthenticated users to `/login`.

### Build Configurations

| Configuration | Environment | Optimisation |
|---|---|---|
| `production` | `environment.prod.ts` | Full optimisation, output hashing, bundle budgets |
| `qa` | `environment.qa.ts` | Optimised, source maps enabled |
| `development` | `environment.ts` | No optimisation, source maps enabled |

API base URLs per environment:

| Environment | `api_url` |
|---|---|
| Development | `http://localhost:8080` |
| QA | `/api` (same origin, proxied by Nginx) |
| Production | `/api` (same origin, proxied by Nginx) |

---

## Infrastructure

### Docker Services

| Service | Image | Port | Notes |
|---|---|---|---|
| `db` | `postgres:17-alpine` | 5432 (published locally only) | Named volume `postgres_data`; healthcheck via `pg_isready` |
| `backend` | Built from `./backend` | 8080 (published locally only) | Depends on `db` (healthy); in prod/QA reachable only through Nginx |
| `frontend` | Built from `./frontend` | 80 (prod/QA) / 4200 (local) | Depends on `backend` |

Both the backend and frontend Dockerfiles use **multi-stage builds**:

- **`dev` stage** — runs the dev server (Spring DevTools / `ng serve`) with source volume-mounted.
- **`builder` stage** — compiles the production artefact.
- **`runtime` stage** — minimal image; backend uses `eclipse-temurin:25-jre-alpine` as a non-root user, frontend uses `nginx:alpine`.

### Nginx

In production/QA the frontend container serves Angular via Nginx with the following configuration:

- `try_files` fallback to `index.html` for client-side SPA routing.
- `/api/` requests are proxied to `http://backend:8080/` with the `/api` prefix stripped (e.g. `/api/auth/login` → `/auth/login`).
- `/oauth2/*`, `/.well-known/oauth-*` and `/mcp` are proxied to the backend unchanged (no `/api` prefix), because MCP clients discover them at fixed paths on the issuer origin.
- Per-IP rate limiting returns `429`: `/api/`, `/oauth2/*`, `/.well-known/oauth-*` and `/mcp` allow 10 requests/s (burst 20); `/api/auth/login`, `/api/auth/register`, `/oauth2/login` and `/oauth2/register` allow 10 requests/min (burst 10).
- Security headers: `X-Frame-Options: SAMEORIGIN`, `X-Content-Type-Options: nosniff`, `X-XSS-Protection`.
