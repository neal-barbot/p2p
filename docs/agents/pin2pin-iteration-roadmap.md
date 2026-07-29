# Pin2Pin 迭代路线

## P0：本周客户交付

- 完成 Source 上传、Parse Revision、Agent 问答和双 Source Pin2Pin 对比。
- 保留 Java 登录和旧版回退。
- 完成自动化测试、部署 SQL、人工冒烟和服务器发布。

## P1：交付后第一轮

- #6：PDF 证据卡、页码定位、引用跳转和不可引用状态。
- #7：将 Report Artifact 持久化，支持恢复、版本和导出；当前首版报告只在本次页面会话中展示。
- #8：恢复 Source 选择、对话、活动 Artifact 和未完成任务。
- #9：断线续传、重试分类、额度和可观测性；首版已具备服务端请求去重。

## P2：SaaS 化

- 将现有 Java Session 升级为 `userId + tenantId + organizationId + role`。
- Workspace/Source/Artifact 全部使用服务端成员关系授权，禁止依赖浏览器状态。
- 增加客户组织、成员邀请、审计日志、套餐和用量账单。
- 把 Wiki 作为可选 Source Provider 接入，不复制 Wiki 数据到前端。

## P3：平台化

- 将 Pin2Pin 固化为 Pi Agent Extension/Skill 套件，共用统一 Agent Runtime。
- 提供 Source Provider、Tool、Artifact Renderer 和行业 Prompt 的扩展协议。
- 增加灰度发布、功能开关、回滚指标和 #10 人工验收门禁。
