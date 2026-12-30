# T15a：`frontend-admin` OAuth 授权确认页（`/oauth/consent`）

## 任务元数据

- **任务编号**：T15a（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T05
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t15a`
- **分支**：`ai/t15a-web-oauth-consent`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `frontend-admin` 落地外部智能体 OAuth 2.1 客户端封装 `src/api/agentOAuth.ts` 与独立授权确认页 `/oauth/consent`，支持未登录跳转租户登录页并安全回跳、展示应用/租户/只读 Scope 声明、允许员工勾选 5 个只读业务域子集并提交授权决策。

参考：`../cxl-ai-copilot-kit/packages/ai-assistant-core/src/index.ts`（`createAgentOAuthClient`）、`frontend-admin/src/router/index.ts`。

## 精准改动清单

1. 新建 `frontend-admin/src/api/agentOAuth.ts`：
   - 基于 `@cxl-ai/ai-assistant-core` 的 `createAgentOAuthClient` 注入租户 Token（`dms_tenant_token`，严禁透传 `X-Tenant-Id`），同时导出业务域中文标签映射（`distributor`/`order`/`commission`/`settlement`/`system`）供授权页与 `T15b` 复用。
2. 新建 `frontend-admin/src/views/oauth/OAuthConsentView.vue`：
   - 遵循 Apple HIG 浅色卡片风格；
   - 未登录租户账号时引导跳转 `/tenant/login?redirect=<encodeURIComponent(fullPath)>`（若仅登录平台端则明确提示需使用租户运营账号登录，不自动使用平台 Token）；
   - 调用 `fetchConsentContext` 渲染应用名称、当前租户名、只读权限声明（`dms:l1:read`）与 `resourceScopeOptions.domains` 多选框（默认勾选 `defaultResourceScopes.domains`）；
   - 支持「同意授权」与「拒绝」提交 `submitAuthorizeDecision`，成功后安全跳转服务端返回的 `redirectUrl`。
3. 修改 `frontend-admin/src/router/index.ts`：
   - 注册独立路由 `/oauth/consent`（不包裹在 `AdminLayout` 内），确保 `resolveRedirect` 兼容带 query 的 `/oauth/consent?...` 站内回跳且仍防御开放重定向。
4. 补充基础 Vitest 单测覆盖：上下文加载、业务域取消勾选提交、拒绝授权与未登录跳转。

## 禁止改动范围

- 严禁修改 `AdminLayout.vue`、`vite.config.ts`、`src/router/modules/system.ts`、`AuditLogListView.vue` 或后端代码。

## 基础范围自检与交付标准

- 在 `frontend-admin` 运行 `pnpm type-check && pnpm test` 通过。
- 在分支 `ai/t15a-web-oauth-consent` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
