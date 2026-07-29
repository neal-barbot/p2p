# Pin2Pin 主站跳转 SSO 设计

## 目标

同一仓库部署为两个实例：主站负责既有 Java 登录，Pin2Pin Agent 实例负责 PDF、解析、Pi 与 Workspace。用户在主站登录后可进入 Agent，不需要再次登录；两端不共享浏览器 Cookie。

本阶段两实例共用同一个 MySQL 数据库和用户表。既有 Agent 登录入口保留，作为上线初期的故障兜底。

## 选择的方案

采用数据库一次性跳转码，不使用跨域共享 Cookie，也不使用可在有效期内重放的无状态 JWT。

主站只把随机明文 code 放在一次跳转 URL 中；数据库只保存 code 的 SHA-256 hash。Agent 通过一次原子更新消费该记录，成功后建立自己的 HTTP Session。

## 交互流程

```text
已登录用户
  -> 主站 GET /chip/compare-v2/launch?workspaceId=...
  -> 主站校验当前 Java Session 与可选 Workspace 访问权限
  -> INSERT handoff(code_hash, user_id, workspace_id, expires_at, consumed_at=null)
  -> 302 https://p2p.example.com/auth/pin2pin/handoff?code=...
  -> Agent 校验并原子消费 code
  -> Agent 写入现有 userid/username/nickname/sex/authority Session 属性
  -> 302 /chip/compare-v2?workspaceId=...
```

`workspaceId` 可选。主站提供时，Agent 仍通过现有 Workspace 服务端授权检查；跳转码不是 Workspace 访问授权的替代品。

## 数据与原子性

新增 `pin2pin_handoff` 表，字段包括：

- `id`：主键。
- `code_hash`：唯一索引，SHA-256 hex；不保存明文 code。
- `user_id`：已登录用户 ID。
- `workspace_uuid`：可空，目标 Workspace UUID。
- `expires_at`：创建后 90 秒。
- `consumed_at`：首次消费时间，可空。
- `created_at`：审计与清理用途。

Agent 消费必须是一条条件更新：仅当 hash 匹配、`consumed_at IS NULL` 且 `expires_at > NOW()` 时将 `consumed_at` 写为当前时间。受影响行数必须为 1；否则统一视为无效、过期或已使用的 code。消费成功后再读取该行并建立 Session。

## 端点与配置

主站新增启动端点：`GET /chip/compare-v2/launch`。它要求现有 Java 登录；未登录按当前登录机制跳转至 `/login`。

Agent 新增消费端点：`GET /auth/pin2pin/handoff`。它只接受 `code`，不会接受任意 `returnUrl`。Agent 的最终页面仅从数据库中的 `workspace_uuid` 构造，或固定为 `/chip/compare-v2`，避免开放重定向。

配置：

```yaml
pin2pin:
  handoff:
    role: ${PIN2PIN_HANDOFF_ROLE:disabled} # issuer 或 consumer
    agent-base-url: ${PIN2PIN_AGENT_BASE_URL:}
    ttl-seconds: ${PIN2PIN_HANDOFF_TTL_SECONDS:90}
```

主站使用 `issuer`，Agent 使用 `consumer`。`agent-base-url` 必须是 HTTPS 的固定受控域名；生产配置缺失或角色错误时，端点返回配置错误，不回退到任意外部 URL。

## 错误、审计与回退

- code 缺失、格式非法、过期、重复消费或数据库记录不存在：Agent 返回 401 的中文错误页，不创建 Session。
- 主站未登录：沿用当前登录跳转。
- 主站未配置 Agent URL、非 HTTPS URL 或不是 issuer：返回 503 配置错误，不生成 code。
- Agent 不是 consumer：拒绝消费。
- 数据库不可用：返回 503，不生成不持久的 code。
- 旧 Java 登录保持可用。需要回退时，将两实例的 `PIN2PIN_HANDOFF_ROLE` 设为 `disabled`，不删除用户、Workspace、Source 或 handoff 审计数据。

过期记录由定时清理任务保留 7 天后删除，便于短期审计和排查；清理不会影响已建立的 Agent Session。

## 验收与测试

1. 未登录请求启动端点不能生成 code。
2. 已登录用户得到到固定 Agent 域名的跳转；数据库中没有明文 code。
3. 合法 code 只成功一次，并在 Agent 上建立与当前用户一致的 Session。
4. 第二次消费、过期 code、篡改 code、错误角色及错误 Agent URL 均拒绝。
5. 带 Workspace UUID 的跳转仍由现有 Workspace 所有权校验拦截越权访问。
6. `disabled` 时旧登录流程保持可用。

## 非目标

本阶段不实现多租户字段、套餐同步、跨项目 OAuth、SSO/SCIM、跨区域数据库复制或完全移除旧 Java 登录。它们在主站成为账户权威后单独迭代。
