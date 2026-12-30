# T14：`frontend-admin` 应用内帮助助手右侧抽屉

## 任务元数据

- **任务编号**：T14（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T05
- **关联 Issue**：Issue #24
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t14`
- **分支**：`ai/t14-web-assistant`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `frontend-admin` 基于 `@cxl-ai/ai-assistant-core` 与 `@cxl-ai/ai-assistant-vue` 落地符合 `docs/DESIGN.md`（Apple HIG 浅色视觉基线）的应用内帮助助手右侧抽屉，支持平台端与租户端双通道自动切换 Token（严禁透传 `X-Tenant-Id`），并在 `AdminLayout.vue` 顶栏同时预置「帮助助手」按钮与账号下拉「已授权 AI 应用」导航入口。

参考：`docs/DESIGN.md`、`frontend-admin/src/layouts/AdminLayout.vue`、`../cxl-ai-copilot-kit/packages/ai-assistant-vue/src/index.ts`。

## 精准改动清单

1. 修改 `frontend-admin/vite.config.ts`：
   - 开发代理补充转发 `/.well-known`、`/oauth/authorize`、`/oauth/token`、`/oauth/register`、`/oauth/revoke`、`/mcp` 至 `http://127.0.0.1:8080`（确保不代理 `/oauth/consent`）。
2. 新建 `frontend-admin/src/api/assistant.ts`：
   - 封装 `createDmsAssistantHeaders(channel)`：租户端读取 `dms_tenant_token`、平台端读取 `dms_platform_token`，显式不包含 `X-Tenant-Id`。
3. 新建 `frontend-admin/src/components/assistant/AssistantDrawer.vue`（及拆分的小子组件如消息气泡/引用折叠）：
   - 采用 Element Plus `ElDrawer`（宽度 `480px–560px`，浅色画布 `#F5F5F7` + 白色卡片 + Apple 蓝 `#0071E3`）；
   - 接入 `useAssistant`：会话列表/新建/删除、按当前路由加载推荐问题、POST SSE 流式输出、停止/重试、安全站内路由链接点击跳转（`splitAssistantContent`）、引用来源折叠、👍/👎 反馈、在线/离线模式徽标、隐私提示、429 限流友好提示；
   - 监听通道切换（`platform` ↔ `tenant`）自动重置并重载对应通道会话。
4. 修改 `frontend-admin/src/layouts/AdminLayout.vue`：
   - 顶栏右侧新增「帮助助手」入口按钮并挂载 `AssistantDrawer`；
   - 租户端账号下拉菜单新增「已授权 AI 应用」项（点击跳转 `/tenant/profile/agent-grants`，平台端不展示）。
5. 补充基础 Vitest 单测覆盖：双通道请求头隔离、离线模式展示、推荐问题点击、SSE 增量渲染与站内链接安全跳转。

## 禁止改动范围

- 严禁修改 `frontend-admin/src/router/**`、`frontend-admin/src/views/oauth/**`、`frontend-admin/src/views/tenant/**`、`frontend-admin/src/api/agentOAuth.ts` 或后端代码。

## 基础范围自检与交付标准

- 在 `frontend-admin` 运行 `pnpm type-check && pnpm test` 通过（聚焦新增与既有单测无回归）。
- 在分支 `ai/t14-web-assistant` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
