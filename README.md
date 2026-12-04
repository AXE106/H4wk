# HAWK OPS

**[English](README.md) | [简体中文](README.zh-CN.md)**

*A modular multi-host remote operations console built on SSH: host assets, web terminal, resource monitoring, batch tasks, and alerts — all in one workbench.*

## Overview

HAWK OPS is a web-based remote operations platform that manages multiple hosts over real SSH connections. The frontend is built with Vue 3 + Vite + TypeScript, the backend runs on Spring Boot 4 + JDK 21, and data is stored in MySQL 8.4.

Key features: host and group management, encrypted SSH credential storage, WebSocket interactive terminal, resource monitoring, process and service management, SFTP file management, multi-host batch tasks, task templates, threshold alerts, and operation auditing. After signing in, you enter a multi-area workbench that supports isolated host workspaces, split panes, favorites, and recent visits.

**Workbench**

![HAWK OPS Workbench](workbench.png)

**Dashboard**

![HAWK OPS Dashboard](dashboard.png)

## Requirements

- JDK 21, Maven 3.9+
- Node.js 20 LTS+
- MySQL 8.4 (or the bundled Docker Compose setup)

## Getting started

```bash
# 1. Prepare configuration: copy the template and replace every CHANGE_ME placeholder
cp .env.example .env

# 2. Start the database (Docker Compose creates the remote_ops database automatically)
docker compose -f deploy/docker-compose.yml up -d

# 3. Start the backend: http://localhost:8080
cd backend && mvn spring-boot:run

# 4. Start the frontend: http://localhost:5173 (/api and /ws are proxied to the backend)
cd frontend && npm install && npm run dev
```

If you are not using Docker Compose and install MySQL 8.4 yourself, **create the database in advance** (Flyway only creates tables, not the database):

```sql
CREATE DATABASE remote_ops CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

On first startup, Flyway creates the schema and the `admin` account; the password is taken from `ADMIN_PASSWORD` in `.env`.

## Misc

<details>
<summary>Environment variables</summary>

Copy `.env.example` to `.env` and replace every `CHANGE_ME`; a real `.env` must never be committed or uploaded.

| Variable | Default | Description |
| --- | --- | --- |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | Local MySQL; password required | Database connection |
| `JWT_SECRET` | Required | Generate with `openssl rand -base64 48` |
| `JWT_EXPIRATION_MS` | `86400000` | Token lifetime (milliseconds) |
| `CREDENTIAL_ENCRYPTION_KEY` | Required | AES-256 key (Base64, exactly 32 bytes after decoding) |
| `ADMIN_PASSWORD` | Required | Initial administrator password |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,...` | Allowed frontend origins |
| `SSH_CONNECT_TIMEOUT_MS` / `SSH_AUTH_TIMEOUT_MS` | `10000` / `15000` | Connect / authentication timeout |
| `SSH_SESSION_IDLE_TIMEOUT_MS` | `1800000` | Session idle timeout |
| `TASK_CORE_POOL_SIZE` / `TASK_MAX_POOL_SIZE` / `TASK_QUEUE_CAPACITY` | `4` / `8` / `50` | Task thread pool |
| `ALERT_AUTO_COLLECT` / `ALERT_COLLECT_INTERVAL_MS` | `true` / `120000` | Automatic metric collection |
| `MYSQL_ROOT_PASSWORD` | Required | MySQL container password |

After changing `CREDENTIAL_ENCRYPTION_KEY`, previously saved credentials can no longer be decrypted; migrate the old ciphertext first.
</details>

<details>
<summary>Build and deployment</summary>

```bash
cd frontend && npm ci && npm run build   # output in frontend/dist/
cd backend && mvn clean package          # output in backend/target/
```

`frontend/dist/` can be served statically by Nginx; see `deploy/nginx/` for the configuration. Release packages must not contain `node_modules/`, `frontend/dist/`, `backend/target/`, `.env`, or `*.local` files; `.gitignore` is already configured accordingly.
</details>

<details>
<summary>Project layout</summary>

```text
remote-ops-console/
├── backend/     # Spring Boot 4 backend: auth / host / credential / ssh / monitor / task / alert / audit
├── frontend/    # Vue 3 frontend: views / layouts / components / config / api / stores / i18n
├── deploy/      # MySQL Compose and Nginx configuration
├── docs/        # installation / architecture / API / database / workbench / visual design system
└── .env.example # Configuration template (a real .env must never be committed)
```
</details>

<details>
<summary>Known limitations</summary>

- The token blacklist is in-memory; multi-instance deployments must switch to a shared cache such as Redis.
- The PTY size is fixed when a session is created; runtime resizes do not send SSH window-change requests.
- Task cancellation only affects queued tasks; remote commands already executing cannot be interrupted.
- Task results are capped at 200KB and truncated beyond that; task history is not archived automatically yet.
- There is no public registration endpoint; users are created by administrators, in line with RBAC requirements.
</details>

<details>
<summary>Docs and security</summary>

- [Installation](docs/installation.md) · [Architecture](docs/architecture.md) · [API](docs/api.md) · [Database](docs/database.md)
- [Workbench design](docs/HAWK-OPS-WORKBENCH-REDESIGN.md) · [Visual design system](docs/VISUAL_DESIGN_SYSTEM.md)
- Production deployments must replace `JWT_SECRET`, `DB_PASSWORD`, `ADMIN_PASSWORD`, and `CREDENTIAL_ENCRYPTION_KEY`, and must be served over HTTPS. If `.env` was ever committed by mistake, rotate all keys and passwords immediately.
</details>
