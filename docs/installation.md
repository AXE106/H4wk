# 安装与配置

## 环境变量

复制 `.env.example` 为 `.env`，按需修改：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/remote_ops?...` | 数据库连接串 |
| `DB_USERNAME` | `root` | 数据库用户 |
| `DB_PASSWORD` | 必须自行设置 | 数据库密码 |
| `JWT_SECRET` | 必须自行生成 | 使用 `openssl rand -base64 48` 生成，解码后至少 32 字节 |
| `JWT_EXPIRATION_MS` | `86400000` | token 有效期（毫秒） |
| `CREDENTIAL_ENCRYPTION_KEY` | 必须自行生成 | AES-256 凭据加密密钥（Base64，解码后 32 字节）；轮换前必须迁移旧密文 |
| `ADMIN_PASSWORD` | 必须自行设置 | 首次启动创建的 admin 初始密码 |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,...` | 允许的前端来源 |
| `MYSQL_ROOT_PASSWORD` | 必须自行设置 | MySQL 容器 root 密码 |

将 `.env.example` 复制为 `.env` 后，务必替换所有 `CHANGE_ME` 值。不要将 `.env` 上传、提交或放入发布包。Docker Compose 会自动读取项目根目录的 `.env`；本地运行 Spring Boot 时，`.env` 不会自动注入进程环境，请在 IDE 的 Run Configuration 中配置变量，或在 PowerShell 中显式设置：

```powershell
$env:DB_PASSWORD = "你的数据库密码"
$env:JWT_SECRET = "你的 Base64 JWT 密钥"
$env:CREDENTIAL_ENCRYPTION_KEY = "你的 Base64 AES-256 密钥"
$env:ADMIN_PASSWORD = "管理员初始密码"
$env:CORS_ALLOWED_ORIGINS = "http://localhost:5173,http://127.0.0.1:5173"
cd backend
mvn spring-boot:run
```

`DB_PASSWORD`、`JWT_SECRET`、`CREDENTIAL_ENCRYPTION_KEY` 和 `ADMIN_PASSWORD` 均为必填配置，应用不再包含可被误用于生产环境的默认密钥。AES 密钥解码后必须恰好为 32 字节；轮换前必须先用旧密钥迁移已有密文。其余可选变量（SSH 超时、任务线程池、告警自动采集）保留内置默认值。

## 数据库

```bash
docker compose -f deploy/docker-compose.yml up -d
```

或自建 MySQL 8.4 并执行：

```sql
CREATE DATABASE remote_ops CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

## 后端

```bash
cd backend
mvn clean package
mvn spring-boot:run
```

验证：`curl http://localhost:8080/api/auth/login`（POST，带 JSON 用户名密码）。

## 前端

```bash
cd frontend
npm install
npm run dev
```

生产构建：`npm run build`，产物在 `frontend/dist`；`node_modules` 仅用于本地开发和构建，不应进入发布压缩包；静态产物可由 Nginx 托管（参考 `deploy/nginx/nginx.conf`）。

## 默认账号

用户名 `admin`，初始密码为你配置的 `ADMIN_PASSWORD`。首次登录后请立即修改密码。
