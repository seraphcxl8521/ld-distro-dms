# Frontend

> 职责：记录前端技术选型、目录边界、实现约定和验证方式。
> 当前状态：`frontend-admin` 已完成 Issue #11 全部页面后端对接并通过独立集成验收与二次复测（Passing，2026-12-29），且已于 2026-12-29 完成组件库全量迁移至 `Element Plus`（含 `@element-plus/icons-vue`，已与 `004` ADR 同步）；Issue #24 已接入 `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue`，落地应用内帮助助手右侧抽屉、`/oauth/consent` 授权确认页、`/tenant/profile/agent-grants`「已授权 AI 应用」页与操作日志外部智能体通道筛选（详见 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)）；`frontend-mobile` 本期不新增 AI 界面，按后续阶段实施。视觉规范见 [DESIGN.md](DESIGN.md)。

## 技术栈与终端划分

前端统一基于 **Vue 3 + Vite + TypeScript + Pinia + pnpm**，按使用角色与发布形态划分为两套独立工程（详见 [004-tech-stack-and-infrastructure.md](design-docs/004-tech-stack-and-infrastructure.md)）：

| 工程目录 | 技术栈与组件库 | 目标终端 | 目标角色与核心场景 |
| --- | --- | --- | --- |
| `frontend-admin` | Vue 3 + Vite + TypeScript + Element Plus（含 `@element-plus/icons-vue`）+ `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue` + Pinia + Vue Router + Axios + Vitest | 桌面浏览器 | 平台超级管理员（租户管理、平台管理员）+ 租户运营后台（工作台、分销商与等级、正逆向订单与订单行、分润规则/试算/明细/冲正、结算账户/流水/提现/打款、业务配置/外部渠道/回调日志/操作日志/IAM）+ 应用内帮助助手与外部智能体授权确认/已授权 AI 应用管理 |
| `frontend-mobile` | uni-app（Vue 3 + Vite + TypeScript CLI 模式）+ Wot Design Uni + Pinia | H5 移动端（优先验收）+ 微信小程序（保持零编译报错） | 分销商工作台（工作台汇总、直推团队、订单与分润明细、资金流水与提现申请） |

## 目录与模块边界

- 两套前端工程独立构建与发布，避免 PC 后台与移动端/小程序打包耦合。
- `frontend-admin/src/` 模块划分：
  - `api/`：按通道与业务域封装 HTTP 客户端、类型定义与导出下载器（`/api/platform/v1/**`、`/api/tenant/v1/**`）；`assistant.ts` 基于 `@cxl-ai/ai-assistant-core` 按通道读取 Token 并注入 `Authorization` 请求头（严禁透传 `X-Tenant-Id`），`agentOAuth.ts` 封装外部智能体授权确认、授权列表/撤销与回跳地址校验。
  - `components/`：跨页面复用业务与安全组件（`DocumentFilterBar`、`ExportCsvButton`、`MoneyText`、`PercentText`、`PiiPlaintextButton`、`DangerConfirmModal`、`PageHeader` 等）与 `assistant/`（`AssistantDrawer` 右侧抽屉、`AssistantPanel`、`AssistantMessageBubble`、`assistantDisplay.ts`）。`DocumentFilterBar` 在任一筛选字段变化时通过 `draft-change` 实时向外抛出当前草稿查询（不触发列表刷新）；`ExportCsvButton` 读取该实时草稿构造导出参数（无需先点查询），导出前预检时间非空与 ≤ 93 天，命中 `422/42219` 弹窗引导缩小范围，命中 `429/42900` 按 `Retry-After` 进入按钮倒计时禁用。
  - `layouts/`：Apple 风格明暗双主题侧边栏 + 毛玻璃顶栏后台外壳；侧边栏按业务分组使用 `el-sub-menu` 支持逐组展开/收起，菜单区独立纵向滚动；顶栏展示租户标志图与租户名称（平台端保留 DMS 平台端默认标识）。
  - `router/`：双通道独立路由树（`/platform/*`、`/tenant/*`）与认证/RBAC 守卫。
  - `stores/`：独立会话存储（`platformAuth`、`tenantAuth`）与 UI 状态（`app`）。
  - `utils/`：纯函数工具（`format.ts` 分/元金额与万分比换算、`time.ts` ISO 时间范围与 93 天校验、`json.ts` 雪花 ID 保精度解析、`permission.ts` 权限判定、`rolePermission.ts` 权限分组与跨组勾选、`distributorTrail.ts` 分销商详情面包屑栈、`distributorTree.ts` 分销商树形组装（按 `parentId` 兼容字符串/数字 ID）、`documentExport.ts` 筛选草稿与导出请求准备、`download.ts` 导出错误/文件名/`Retry-After` 解析与 Blob 下载副作用、`theme.ts` 明暗模式持久化/切换、租户主题色 CSS 变量生成与对比度校正、文档标题应用；CSV 请求由 `api/http.ts` 的 `exportCsvBlob` 发起）。
  - `views/`：按 `auth/`、`platform/`、`tenant/`、`oauth/`、`error/` 分域组织页面与抽屉组件；`views/oauth/OAuthConsentView.vue` 与 `useOAuthConsent.ts` 落授权确认页，`views/tenant/profile/AgentGrantsView.vue` 与 `useAgentGrants.ts` 落「已授权 AI 应用」页。
- `frontend-mobile/src/` 模块划分：
  - `api/`：对接 `/api/distributor/v1/**`，浏览器专属下载逻辑严格使用 `#ifdef H5` 条件编译，保证 `build:mp-weixin` 零报错。
  - `pages/`：登录/注册页 + 4 Tab（工作台、团队、明细、我的）及提现/改密等子页。
  - `stores/`：分销商会话、租户编码记忆与个人快照状态。

## 数据、认证与状态约定

- **通道与会话隔离**：
  - `frontend-admin` 采用**单应用双登录入口**（`/platform/login` 与 `/tenant/login`，登录页支持互切），两套会话使用独立本地存储 Key（如 `dms_platform_token` 与 `dms_tenant_token`）和独立路由前缀，支持同一浏览器不同标签页同时联调平台端与租户端而不串号。
  - `frontend-mobile` 仅对接 `/api/distributor/v1/**`；`tenantCode` 支持从 URL Query（`?tenantCode=...`）自动带入、本地记忆上次登录租户编码以及手动输入三合一。
  - 三端均通过 `Authorization: Bearer <token>` 传递凭证，不传 `X-Tenant-Id`，完整契约见 [006-api-contract-and-auth.md](design-docs/006-api-contract-and-auth.md)。
- **RBAC 权限控制（租户端）**：
  - 登录后从 `/api/tenant/v1/auth/me` 或登录响应加载 `permissions`；侧边栏菜单、路由守卫与页面操作按钮（含 `export:execute`、`pii:decrypt`、`withdrawal:approve`、`payout:retry` 等）统一按权限点过滤，手动输入无权限路由展示 403 页面。
- **全局异常与中断态拦截（双端统一，带并发防抖）**：
  - `HTTP 401`：清理当前通道本地 Token，弹出单次轻提示并携 `redirect` 跳转至对应通道登录页。
  - `HTTP 403`（普通无权限）：保持登录态，提示无权执行该操作。
  - `TENANT_SUSPENDED` / `40305 DISTRIBUTOR_NOT_ACTIVE`：清理当前通道会话并跳转登录页，明确告知租户停用或分销商非活跃状态原因。
  - CSV 导出 `HTTP 422 / code=42219`（超行数上限）与 `HTTP 429 / code=42900`（频次限流 + `Retry-After`）由导出器统一解析并反馈至 UI 倒计时与提示。
- **无后端 Dashboard 汇总接口约定**：
  - 保持纯前端实现范围，不新增后端统计接口；平台端默认首页为「租户管理」，租户端首页为基于现有分页接口 `total` 拼装的轻量待办工作台，分销商端首页复用 `profile` / `upgrade-progress` / `commission/summary` / `settlement/account`。
- **分销商列表树状视图**：`DistributorListView` 支持「列表 / 树状」切换；树状模式调用 `GET /api/tenant/v1/distributors/tree` 获取全量扁平列表，前端按 `parentId` 组装层级，支持展开全部/收起全部；筛选条件复用列表筛选参数，后端自动补齐命中节点的祖先节点以保持树结构。
- **单据查询列表统一约定**：
  - 列表默认传 `withTotal=false` 跳过 count；左下 `DocumentCountHint` 显示 `共 ? 条`，点击 `?` 复用同一列表接口传 `withTotal=true&pageNo=1&pageSize=1` 取 `total`；`DocumentPager` 提供上一页/下一页、每页条数（10/20/50/100）与跳页，下一页可用性按当前页是否满页判断。
  - 表格启用 `show-summary` + `utils/tableSummary.ts`，仅对配置的金额/数量列汇总当前页；结算账户列表也已接入同一套合计行、按需计数与分页。
  - 页面根使用 `document-page` 三段式布局（筛选固定、表格内部滚动、分页固定底部）。
  - 关联 ID / 单号点击下钻：逆向订单与订单行明细的分销商 ID 打开分销商明细；分销商列表上级 ID、结算账户分销商 ID 同样打开分销商明细；资金流水账户 ID 打开结算账户明细、业务单号按 `bizType` 打开对应分销订单 / 逆向订单 / 提现申请（`MANUAL_CLEARANCE` 打开结算账户明细）。
  - `PiiPlaintextButton` 统一为纯眼睛图标按钮（不展示「查看明文 / 隐藏明文」文字，仅保留悬停 title 与 aria-label），用于分销商手机号、租户账号手机号、提现收款信息等 PII 字段；提现收款明文格式化复用 `utils/payee.ts`。
  - 所有列表「操作」列右对齐（`align="right"`），多按钮容器使用 `justify-content: flex-end`。
- **操作日志页面**：`/tenant/system/audit-logs`（`AuditLogListView.vue`，权限 `audit:read`）位于「系统与集成」分组，调用 `GET /api/tenant/v1/audit-logs`，支持操作人 ID、渠道（租户后台/分销商端/外部智能体 `agent`）、动作、结果与时间范围筛选，展示操作时间、渠道、操作人 ID、动作、对象类型/ID、结果、客户端 IP、详情与 TraceId；列表遵循 `withTotal=false` + `DocumentCountHint` + `DocumentPager` 与 `document-page` 自适应布局。
- **应用内帮助助手与外部智能体界面（Issue #24 落地，详见 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)）**：
  - **应用内帮助助手**：`AdminLayout` 顶栏提供助手入口并挂载 `AssistantDrawer`（520px 右侧抽屉，按当前通道重建面板）；平台端与租户端分别读取 `dms_platform_token` / `dms_tenant_token`，不传 `X-Tenant-Id`；基于 `@cxl-ai/ai-assistant-core` 的 SSE 流请求（`POST /api/assistant/chat/stream`，`Accept: text/event-stream`）实现流式回答、离线 BM25 降级模式提示、历史会话/反馈与授权站内路由直达（链接路径需通过 `resolveAssistantLinkPath` 过滤）。
  - **外部智能体授权确认页**：独立路由 `/oauth/consent`（不经双通道布局），仅使用租户端 Token；未登录跳转 `/tenant/login?redirect=<完整授权路径>` 并在登录后安全回跳；仅检测到平台端登录时提示改用租户运营账号登录而不使用平台 Token；展示应用/租户与 `dms:l1:read` 只读 Scope，允许租户运营账号勾选 5 个只读业务域子集后同意或拒绝；服务端返回的回调地址仅允许 `http`/`https`，否则阻止跳转。
  - **已授权 AI 应用页**：`/tenant/profile/agent-grants`（隐藏路由，由账号下拉菜单「已授权 AI 应用」进入），展示应用名称、应用标识、已授权业务域中文标签、授权时间、最近调用时间、过期时间与状态，支持二次确认后撤销授权；具备 `iam:user:read` 或 `iam:user:write` 的租户管理员可查看/撤销本租户内其他账号授权（后端 `GrantView` 暂未返回所有者字段，管理员视图所有者列暂显示 `-`）。
  - **依赖与构建**：阶段 1 在 `frontend-admin/package.json` 以本地 `file:` 引用 `packages/ai-assistant-core` 与 `packages/ai-assistant-vue`，严禁提交预编译产物；Docker 镜像通过 BuildKit `cxl_kit` 在构建阶段内编译基础库前端包（见 [RELIABILITY.md](RELIABILITY.md)）。
- **金额、比例与时间契约**：
  - 接口金额为整型分（`Long`），比例为整型万分比（`10000 = 100%`），前端统一通过 `utils/` 纯函数进行无浮点误差的展示与提交转换。
  - 单据查询时间范围遵循左闭右开 `[from, to)` 的 ISO-8601 `LocalDateTime` 格式，导出强制校验已选起止时间且跨度 ≤ 93 天。

## 样式与主题

- 采用 **Element Plus CSS 变量（Design Token）+ 少量 SCSS 覆写**（`styles/apple-theme.scss`），不引入 Tailwind CSS / UnoCSS 等额外原子化 CSS 框架。
- 支持**浅色 / 暗色双主题**与**简体中文**，视觉风格遵循 Apple HIG；明暗偏好保存在浏览器 `localStorage`（`dms-theme`），通过 `html[data-theme]` 切换 `--apple-*` 与 Element Plus `--el-*` 变量，顶栏、平台端/租户端登录页与 OAuth 授权确认页均提供 `ThemeToggle` 切换入口。
- **租户独立品牌**：每个租户可在「系统与集成 → 业务配置 → 品牌外观」独立配置租户名称、标志图（上传 ≤300KB 图片或填写站内路径/外链）与主题色（`#RRGGBB`）；后端 `GET/PUT /api/tenant/v1/setting/branding`（`tenant:setting:read` / `tenant:setting:write`）持久化至 `tnt_tenant.logo_url`、`tnt_tenant.theme_color`、`tnt_tenant.tenant_name`，`/api/tenant/v1/auth/me` 返回 `tenantName` / `tenantLogoUrl` / `tenantThemeColor`。前端登录后按当前租户应用主题色 CSS 变量、标志图与文档标题，退出或切换到平台端时清理租户品牌并恢复默认主题色；主题色生成 `--apple-primary*` 与 Element Plus `--el-color-primary-light-*`，并按 WCAG 对比度在浅色/暗色背景上自动校正可读性。
- 侧边栏按 `meta.menuGroup` 分组渲染为可折叠的 `el-sub-menu`（默认全部展开），分组标题复用首个菜单图标；折叠侧边栏时分组以弹出菜单展示；菜单区保留独立纵向滚动条。
- 完整 Token 与交互规范见 [DESIGN.md](DESIGN.md)。

## 构建与测试

- `frontend-admin`：`pnpm install`、`pnpm type-check`（`vue-tsc --noEmit`）、`pnpm test`（Vitest 核心逻辑单测，覆盖 `rolePermission`/`distributorTrail`/`documentExport`/`tableSummary`/`payee`/`theme` 等纯函数与 Issue #24 的帮助抽屉/授权确认页/已授权应用页/操作日志筛选、租户品牌应用/清理等；最新实测文件与用例数见 [QUALITY_SCORE.md](QUALITY_SCORE.md)）、`pnpm build`（`vue-tsc --noEmit && vite build`）。
- `frontend-mobile`：`pnpm install`、`pnpm type-check`、`pnpm build:h5`、`pnpm build:mp-weixin`。
- 工具链版本：`frontend-admin` 使用 Vite 8.4.6 + Vitest 5.1.2 + vue-tsc 3.4.5（Node 需 `^22.12.0 || >=24.0.0`）；`frontend-mobile` 因 `@dcloudio/vite-plugin-uni` peer 精确要求保持 Vite 5.2.8，`vue-tsc` 使用 3.4.5。
- 统一入口：根目录 `make verify-frontend` 依次执行两端检查、单测与构建；交付验收另须结合真实后端执行浏览器核心链路联调验证。

## 维护规则

- 前端实现变化时同步更新本文件、[DESIGN.md](DESIGN.md) 与 [QUALITY_SCORE.md](QUALITY_SCORE.md)；AI 界面变化同时同步 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)。
