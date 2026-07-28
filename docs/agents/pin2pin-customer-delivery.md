# Pin2Pin 客户交付运行手册

## 本次可交付范围

- 继续使用现有 Java Session 登录，不改变客户现有账号体系。
- `/chip/compare-v2?workspaceId=<workspace.uuid>` 提供 Pi Agent WebUI。
- 没有 Source 时可直接进行通用 Agent 问答。
- 上传 PDF 后由服务端生成稳定 `sourceId`，异步创建 Docling Parse Revision。
- Docling 不可用时允许 PDFBox 降级；界面明确显示 `degraded`。
- 只有当前用户、当前 Workspace、当前 Parse Revision 匹配的 Source 才能进入问答或 Pin2Pin 对比。
- 选择至少两份可用 Source 后，可生成流式 Pin2Pin 报告并查看 Agent 执行轨迹。
- 旧版 `/chip/compare` 保留为回退入口。

## 部署前置

1. 在目标 MySQL 执行 `src/main/resources/sql/20260728_pin2pin_workspace_sources.sql`。
2. 配置现有数据库、文件目录和 Java 登录环境。
3. 设置 `CHIP_COMPARE_V2_ENABLED=true`，否则新版入口会回退到 `/chip/compare`。
4. 配置一对匹配的 `RSA_PUBLIC` 与 `RSA_PRIVATE`。前端登录页会使用 Java 服务注入的公钥，私钥只能保存在服务器密钥管理或环境变量中。
5. 通过服务器环境变量配置模型密钥；不要将密钥写入仓库或浏览器。
6. 确认 Pi CLI、比较扩展与 Docling 服务可用。Pi 或 Docling暂时不可用时，现有 DeepSeek/PDFBox 回退仍可工作。
7. 如需调整单 PDF 上限，设置 `PIN2PIN_SOURCE_MAX_BYTES`；默认 64 MiB。

## 构建

```bash
cd pin2pin-ui
npm ci
npm run check
npm test
npm run test:browser
cd ..
./mvnw test
./mvnw package -DskipTests
```

前端生产产物由 Vite 写入 `src/main/resources/static/pin2pin-v2/`，随后随 Spring Boot JAR 一起发布。

## 客户验收

1. 使用现有 Java 账号登录。
2. 打开一个属于该账号的 `workspaceId`；用其他账号打开时必须返回 403。
3. 不上传文件，向 Agent 提问一次，确认看到流式 Markdown。
4. 上传两份真实芯片 PDF，确认状态从“解析中”变为“可用”或“降级可用”。
5. 选择两份 Source，点击“生成 Pin2Pin 对比”。
6. 确认对话区持续输出，Artifacts 区出现结构化报告，执行轨迹不会混进报告 Markdown。
7. 修改请求里的 `sourceId` 或 `parseRevisionId`，确认服务端拒绝请求。
8. 点击“返回旧版”，确认 `/chip/compare` 仍可使用。

## 回退

关闭新版入口或让客户直接使用 `/chip/compare`。新表 `pin2pin_source` 和已上传 PDF 可以保留，回退不需要删除数据。
