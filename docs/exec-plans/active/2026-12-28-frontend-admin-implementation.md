# frontend-admin PC 管理端完整实现（Issue #11）

- 状态：Active
- 负责人：主协调者（Antigravity）+ 委派智能体（Antigravity / Claude / Pi）
- 开始日期：2026-12-28
- 关联 Issue：[seraphcxl8521/ld-distro-dms#11](https://github.com/seraphcxl8521/ld-distro-dms/issues/11)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin`（Orca identity：`wt2:local:caa79052-a502-4979-a0c1-ca9687b180b6`）
- 主集成分支：`feat/frontend-admin-integration`
- 子任务 Spec 目录：`docs/exec-plans/active/specs/issue-11/`
- 关联文档：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[SECURITY.md](../../SECURITY.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[008-iam-auth-rbac-and-tenant-context.md](../../design-docs/008-iam-auth-rbac-and-tenant-context.md)、[013-document-query-time-fields-and-controlled-export.md](../../design-docs/013-document-query-time-fields-and-controlled-export.md)

## 目标

按 Apple HIG 浅色视觉基线与双通道隔离架构，完整实现 `frontend-admin`（平台超级管理员端 + 租户运营端）全部 14 个后端 Controller 对应的业务页面、RBAC 权限控制、PII 按需明文查看、高危操作二次确认、全仓统一单据时间筛选与受控 CSV 导出，并通过类型检查、基础范围 Vitest 单测、生产构建及真实后端浏览器核心链路验收。

## 编排策略与执行治理

- **三波次 DAG**：
  - **Wave 1（串行底座，6 项）**：在主工作树 `feat/frontend-admin-integration` 顺序完成并提交中文基线 commit（不开新工作树）；按模块拆分 `src/router/modules/*.ts`，保障 Wave 2 文件级零冲突。
  - **Wave 2（全业务域并行，16 项）**：从 Wave 1 基线切出独立 Orca 子工作树与独立分支，按 **3–4 个并发槽位滚动执行**，完成后逐个合入 `feat/frontend-admin-integration` 并清理子工作树。
  - **Wave 3（串行合入与基础验证，3 项）**：回到主工作树完成工作台、基础范围 Vitest 单测、`make verify-frontend` 与真实后端浏览器联调验收。
- **难度与智能体委派映射**：
  - 难度 `4` → `antigravity`
  - 难度 `3` → `claude`
  - 难度 `2` / `1` → `pi`
- **5 分钟巡检与 30 分钟熔断**：
  - 每 5 分钟巡检一次运行中的子任务进度。
  - 任意子任务运行接近 **30 分钟** 时，先要求该智能体在对应 Spec 文件的「已完成记录（用于超时熔断续接）」节写明已完成文件、已验证项、未完成项与接续点，再停止任务并二次拆细，后续任务跳过已完成部分。
- **全中文约束**：所有文档、Spec、Git commit message、代码注释及 Issue/工作树 comment 一律使用简体中文。

## 子任务总表与进度跟踪

### Wave 1：底座与通用组件（主工作树 `feat/frontend-admin-integration`，不开新工作树）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T1.1 | 依赖、Apple HIG 主题 Token 与全局样式底座 | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T1.1](specs/issue-11/T1.1-theme-and-deps.md) |
| [ ] | T1.2 | 纯函数工具层（金额/万分比/时间/93天/RBAC/CSV下载） | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T1.2](specs/issue-11/T1.2-core-utils.md) |
| [ ] | T1.3 | 双通道 HTTP 拦截器、全局防抖与认证 Store | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T1.3](specs/issue-11/T1.3-http-and-auth-stores.md) |
| [ ] | T1.4 | 双登录页、Apple 布局外壳与模块化 RBAC 路由骨架 | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T1.4](specs/issue-11/T1.4-login-layout-router.md) |
| [ ] | T1.5 | 通用展示与安全护栏组件（PII 30s 明文、高危二次确认） | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T1.5](specs/issue-11/T1.5-shared-security-components.md) |
| [ ] | T1.6 | 通用单据筛选栏与受控 CSV 导出按钮组件 | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T1.6](specs/issue-11/T1.6-filter-and-export-components.md) |

### Wave 2：全业务域并行开发（每项独立 Orca 子工作树 + 独立分支，3–4 并发滚动）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 子分支名 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T2.1 | 平台端：租户管理全功能 | 6m | 3 | `feat/admin-platform-tenants` | `claude` | [T2.1](specs/issue-11/T2.1-platform-tenants.md) |
| [ ] | T2.2 | 平台端：平台管理员管理 | 4m | 1 | `feat/admin-platform-admins` | `pi` | [T2.2](specs/issue-11/T2.2-platform-admins.md) |
| [ ] | T2.3 | 租户端：分销商等级管理 CRUD | 5m | 2 | `feat/admin-distributor-tiers` | `pi` | [T2.3](specs/issue-11/T2.3-distributor-tiers.md) |
| [ ] | T2.4 | 租户端：分销商列表与状态治理 | 7m | 3 | `feat/admin-distributor-list` | `claude` | [T2.4](specs/issue-11/T2.4-distributor-list.md) |
| [ ] | T2.5 | 租户端：分销商详情抽屉、紧凑子树与日志 | 6m | 3 | `feat/admin-distributor-detail` | `claude` | [T2.5](specs/issue-11/T2.5-distributor-detail.md) |
| [ ] | T2.6 | 租户端：分销订单列表、详情抽屉与导出 | 6m | 2 | `feat/admin-orders` | `pi` | [T2.6](specs/issue-11/T2.6-orders.md) |
| [ ] | T2.7 | 租户端：订单行明细与逆向订单页面（含导出） | 5m | 2 | `feat/admin-order-items-reverse` | `pi` | [T2.7](specs/issue-11/T2.7-order-items-reverse.md) |
| [ ] | T2.8 | 租户端：分润全量 API 与分润规则列表页 | 5m | 2 | `feat/admin-commission-rule-list` | `pi` | [T2.8](specs/issue-11/T2.8-commission-rule-list.md) |
| [ ] | T2.9 | 租户端：分润规则独立配置页（覆盖 + 交互试算） | 8m | 4 | `feat/admin-commission-rule-editor` | `antigravity` | [T2.9](specs/issue-11/T2.9-commission-rule-editor.md) |
| [ ] | T2.10 | 租户端：分润明细（含详情抽屉）与分润冲正（含导出） | 5m | 2 | `feat/admin-commission-records` | `pi` | [T2.10](specs/issue-11/T2.10-commission-records.md) |
| [ ] | T2.11 | 租户端：结算账户（止付/人工核销）与资金流水（含导出） | 6m | 3 | `feat/admin-settlement-accounts` | `claude` | [T2.11](specs/issue-11/T2.11-settlement-accounts.md) |
| [ ] | T2.12 | 租户端：提现申请（详情/收款人明文/审批打款/导出） | 7m | 3 | `feat/admin-settlement-withdrawals` | `claude` | [T2.12](specs/issue-11/T2.12-settlement-withdrawals.md) |
| [ ] | T2.13 | 租户端：打款执行单列表与受控 CSV 导出 | 4m | 1 | `feat/admin-settlement-payouts` | `pi` | [T2.13](specs/issue-11/T2.13-settlement-payouts.md) |
| [ ] | T2.14 | 租户端：业务配置与外部渠道（含一次性密钥弹窗） | 6m | 3 | `feat/admin-system-channels` | `claude` | [T2.14](specs/issue-11/T2.14-system-channels.md) |
| [ ] | T2.15 | 租户端：外部回调日志列表与详情抽屉 | 4m | 1 | `feat/admin-system-callbacks` | `pi` | [T2.15](specs/issue-11/T2.15-system-callbacks.md) |
| [ ] | T2.16 | 租户端：运营账号（明文手机号）与角色权限树 | 6m | 3 | `feat/admin-system-iam` | `claude` | [T2.16](specs/issue-11/T2.16-system-iam.md) |

### Wave 3：合入、基础测试与联调验收（主工作树 `feat/frontend-admin-integration`，不开新工作树）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T3.1 | 合入 Wave 2 全分支、清理子工作树、实现租户运营工作台 | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T3.1](specs/issue-11/T3.1-merge-and-workbench.md) |
| [ ] | T3.2 | 基础范围 Vitest 单测 + `Makefile` 接入与 `make verify-frontend` | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T3.2](specs/issue-11/T3.2-unit-tests-and-verify.md) |
| [ ] | T3.3 | 真实后端 + 浏览器核心链路联调验收与 `QUALITY_SCORE.md` 归档 | 8m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T3.3](specs/issue-11/T3.3-e2e-verification-and-archive.md) |

## 验证

- 命令或检查：
  - `cd frontend-admin && pnpm type-check && pnpm test && pnpm build`
  - `make verify-frontend`
  - 真实后端 + 浏览器核心链路联调
- 预期结果：
  - 类型检查、基础范围单测与生产构建全部 0 报错；
  - 平台端与租户端核心链路联调通过，无控制台未捕获异常、无跨通道 Token 串号。

## 结果（完成时填写）

- 实际结果：待执行
- 验证证据：待执行
- 与计划的偏差：待执行
- 遗留技术债：待执行
