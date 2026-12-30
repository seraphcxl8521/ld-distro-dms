# T15b：`frontend-admin` 已授权 AI 应用页与操作日志筛选

## 任务元数据

- **任务编号**：T15b（DAG 依赖展开层，优先级 P2）
- **前置依赖**：T15a
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t15b`
- **分支**：`ai/t15b-web-agent-grants`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

复用 `T15a` 建立的 `src/api/agentOAuth.ts`，在 `frontend-admin` 落地租户运营账号的「已授权 AI 应用」管理页（含租户管理员视角查看/吊销本租户内其他账号授权），并在「系统与集成 → 操作日志」页面增加 `agent`（外部智能体）通道筛选。

参考：`frontend-admin/src/router/modules/system.ts`、`frontend-admin/src/views/tenant/system/AuditLogListView.vue`。

## 精准改动清单

1. 新建 `frontend-admin/src/views/tenant/profile/AgentGrantsView.vue`：
   - 遵循 Apple HIG 浅色卡片与表格风格；
   - 展示已授权外部智能体列表：应用名称、`clientId`、已授权业务域中文标签、授权时间、最近调用时间、过期时间、状态（`ACTIVE`/`REVOKED`）；
   - 支持单应用二次确认一键撤销（`ElMessageBox.confirm`），撤销后立即刷新列表；
   - 当账号具备租户管理员权限（`iam:user:read` / `iam:user:write`）时展示所属账号列，支持查看与吊销本租户内授权记录。
2. 修改 `frontend-admin/src/router/modules/system.ts`：
   - 注册隐藏路由 `/tenant/profile/agent-grants`（`meta: { channel: 'tenant', title: '已授权 AI 应用', hidden: true }`，不要求额外业务权限，所有已登录租户运营账号均可管理本人授权）。
3. 修改 `frontend-admin/src/views/tenant/system/AuditLogListView.vue`（及对应类型定义如有）：
   - 通道筛选选项与通道标签映射补充 `agent`（显示为「外部智能体」）。
4. 补充基础 Vitest 单测覆盖：授权列表渲染、确认撤销调用与操作日志 `agent` 通道筛选。

## 禁止改动范围

- 严禁修改 `AdminLayout.vue`、`vite.config.ts`、`src/router/index.ts`、`src/views/oauth/**` 或后端代码。

## 基础范围自检与交付标准

- 在 `frontend-admin` 运行 `pnpm type-check && pnpm test` 通过。
- 在分支 `ai/t15b-web-agent-grants` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - 新建 `frontend-admin/src/views/tenant/profile/AgentGrantsView.vue` 与 `useAgentGrants.ts`：展示应用名称、`clientId`、已授权业务域中文标签、授权时间、最近调用时间、过期时间、状态（生效中/已撤销），支持 `ElMessageBox.confirm` 二次确认撤销并刷新列表；具备 `iam:user:read` / `iam:user:write` 时展示「所属账号」列。
  - 修改 `frontend-admin/src/router/modules/system.ts`：注册隐藏路由 `/tenant/profile/agent-grants`（`channel: 'tenant'`、`title: '已授权 AI 应用'`、`hidden: true`，无额外业务权限）。
  - 修改 `frontend-admin/src/api/auditLog.ts` 与 `frontend-admin/src/views/tenant/system/AuditLogListView.vue`：抽出 `AUDIT_CHANNEL_OPTIONS` / `AUDIT_CHANNEL_LABELS` / `auditChannelLabel` 并补充 `agent`（「外部智能体」）通道筛选与标签映射。
  - 新增 `frontend-admin/src/views/tenant/profile/__tests__/agentGrants.spec.ts`（6 例）与 `frontend-admin/src/api/__tests__/auditLog.spec.ts`（3 例）：覆盖列表加载与标签渲染、确认撤销调用与刷新、取消失败处理、管理员权限判定、所属账号回退及 `agent` 通道筛选。
- 验证命令与结果：
  - `cd frontend-admin && pnpm type-check && pnpm test` → `vue-tsc --noEmit` 通过；`Test Files 20 passed (20) / Tests 105 passed (105)`。
- 剩余未完成项：后端 `AgentGrantView` 暂未返回所有者账号字段（`userId`/`username`），管理员视角「所属账号」列已兼容可选字段，当前无字段时回退显示 `-`；后续后端补充 owner 字段后无需改前端类型即可展示。
