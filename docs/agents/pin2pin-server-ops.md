# Pin2Pin 服务器上线与回退清单

适用范围：本仓库的 Java/Spring 应用、MySQL 与 PyMuPDF4LLM（仅文字层 PDF，无 OCR）。本清单不替换 SaaS 主站的用户登录；当前版本继续使用现有 Java 登录和会话。

## 架构与部署位置

可以把 Pin2Pin 完整应用独立部署到一台 Agent 服务器，然后由主站 Nginx 反代到它。当前 Agent、PDF 解析、上传、Workspace API 都在同一个 Spring 应用中，**不能只拆出 Agent 进程而保持其它 API 不变**。本周上线的最稳妥形态是：

```text
用户浏览器 -> 主站 Nginx -> p2p-agent-server:8080 (Spring + PyMuPDF4LLM)
                              -> MySQL
                              -> DeepSeek API
```

优先用独立子域名，例如 `p2p.example.com`。如果必须放在主站路径 `/chip/` 下，反代必须同时覆盖 `/chip/`、`/api/`、`/files/` 与 `/pin2pin-v2/`；并且现有 Java 会话 Cookie 必须在该域名/路径下可用。不要把 DeepSeek 密钥或 MySQL 端口暴露给浏览器。

## 首次部署

1. 在服务器安装 Docker Engine 与 Docker Compose plugin，并把仓库部署到一个专用目录。例如：

   ```bash
   git clone <YOUR_REPOSITORY_URL> /srv/pin2pin
   cd /srv/pin2pin
   ```

2. 确认服务器使用 Docker Compose v2.24.4 或更高版本（生产覆盖层使用 Compose 的 `!override` / `!reset` 标签避免暴露端口），然后创建仅该机器可读的环境文件（不要提交）：

   ```bash
   install -m 600 /dev/null .env.production
   ```

   至少写入以下值，其中所有 `CHANGE_ME` 均须替换为随机值：

   ```dotenv
   DEEPSEEK_API_KEY=CHANGE_ME
   AGENT_JWT_SECRET=CHANGE_ME_LONG_RANDOM_SECRET
   MYSQL_ROOT_PASSWORD=CHANGE_ME_DATABASE_ROOT_PASSWORD
   ```

   `docker-compose.production.yml` 会从此文件注入 MySQL、DeepSeek 与 Agent JWT 密钥，并将应用端口限制为服务器本机；不得将生产口令写回 Git。

3. 构建并启动：

   ```bash
   docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml build app
   docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml up -d mysql app
   docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml ps
   ```

4. 在服务器本机做只读验证：

   ```bash
   chmod +x scripts/pin2pin-deploy-check.sh
   PIN2PIN_BASE_URL=http://127.0.0.1:8080 ./scripts/pin2pin-deploy-check.sh
   ```

5. 配置外部 Nginx 后，再从外部域名验证：

   ```bash
   PIN2PIN_BASE_URL=https://p2p.example.com ./scripts/pin2pin-deploy-check.sh
   ```

## Nginx 反代示例

此例将 Pin2Pin 放在独立子域名。TLS 证书配置由现有主站管理；下面只展示 upstream 规则。

```nginx
server {
    listen 443 ssl http2;
    server_name p2p.example.com;

    client_max_body_size 512m;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 360s;
        proxy_send_timeout 360s;
        proxy_buffering off;
    }
}
```

`proxy_buffering off` 是流式回答正确逐段显示所必需的。反代完成后，浏览器应能访问 `/login`、`/chip/compare-v2`，且静态资源 `/static/pin2pin-v2/index.html` 可返回 200。

## 已存在的 Workspace 标题

`NS800RT replacement study` 是数据库中已有 Workspace 的 `title`，不是前端内置标题。发布构建不会自动修改旧数据。先备份，再用该 Workspace 的实际 UUID 精确更新：

```sql
SELECT id, uuid, title FROM session WHERE uuid = 'YOUR_WORKSPACE_UUID';
UPDATE session
SET title = 'Pin2Pin comparison study'
WHERE uuid = 'YOUR_WORKSPACE_UUID'
  AND title = 'NS800RT replacement study';
```

执行后刷新页面即可；不要使用没有 `WHERE uuid = ...` 的批量更新。

## 更新发布

GitHub Actions 会在 Pull Request 和 `main` / `codex/**` 分支上运行 CI；`main` 或 `v*` tag 会发布镜像到 `ghcr.io/<owner>/p2p`。当前没有服务器 SSH/OIDC 凭证，因此镜像发布后仍由本清单的受控命令完成服务器升级，避免把服务器访问密钥放进仓库。

```bash
cd /srv/pin2pin
git fetch origin
git checkout <RELEASE_COMMIT_OR_TAG>
docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml build app
docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml up -d --no-deps app
PIN2PIN_BASE_URL=https://p2p.example.com ./scripts/pin2pin-deploy-check.sh
docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml logs --tail=200 app
```

发布验收还应手工完成：登录、上传一份带文字层的 PDF、确认 Parse 状态为 ready、选择两份 Source、开始流式对比并检查 Markdown 和引用。

## 回退

回退只替换应用镜像，不删除 MySQL volume 或 `files`。先保存当前提交号，然后切回上一个已验证版本：

```bash
cd /srv/pin2pin
git rev-parse HEAD
git checkout <PREVIOUS_GOOD_COMMIT_OR_TAG>
docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml build app
docker compose --env-file .env.production -f docker-compose.yml -f docker-compose.production.yml up -d --no-deps app
PIN2PIN_BASE_URL=https://p2p.example.com ./scripts/pin2pin-deploy-check.sh
```

禁止在回退过程中执行 `docker compose down -v`，这会删除数据库 volume。
