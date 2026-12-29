# frontend-admin Element Plus 迁移验收 Bug 修复实现计划（Issue #13 / PR #14）

- **状态**：Completed
- **创建日期**：2026-12-29
- **关联 Issue**：[#13 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus](https://github.com/seraphcxl8521/ld-distro-dms/issues/13)
- **关联 Draft PR**：[#14 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus (#13)](https://github.com/seraphcxl8521/ld-distro-dms/pull/14)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-element-plus`
- **主分支**：`feat/frontend-element-plus`
- **子任务 Spec 目录**：`docs/exec-plans/active/2026-12-29-frontend-element-plus-bugfix-specs/`
- **来源依据**：[2026-12-29-frontend-element-plus-acceptance.md](../completed/2026-12-29-frontend-element-plus-acceptance.md)（317 项断言 316 PASS / 1 FAIL，判定 Passing，遗留 2 项 Low 非阻断）
- **关联文档**：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

## 修复目标与范围边界

修复 Element Plus 迁移独立集成验收中记录的 2 项 Low 缺陷，消除唯一 FAIL 项并统一分润域窄组合输入框视觉：

1. **Low-1（迁移引入，视觉缺陷）**：`frontend-admin/src/views/tenant/commission/components/RuleOverrideSection.vue` 覆盖抽屉 `.entry-row` 中层级序号/等级序号 `el-input`（宽 `132px`，带 `#prepend` / `#append`）缺少 `.el-input-group__prepend` / `.el-input-group__append` padding 覆写，导致输入区被压缩至约 `2px`；参考同域 `CommissionRuleEditView.vue` 的 `.rate-row` 补齐 `padding: 0 10px` 覆写，并同步核查 `RuleSimulatePanel.vue` 的 `.chain-row`（宽 `124px` 的 `#prepend>等级 L`）补充同款覆写，保持分润域组合输入框视觉一致。
2. **Low-2（基线既有，A1.5 1 FAIL）**：`frontend-admin/src/views/tenant/settlement/components/SettlementAccountDetailDrawer.vue` 账户基础信息区目前使用自定义 `.detail-meta` 网格而非 `el-descriptions`，替换为 `<el-descriptions :column="2" border size="small">`（保留分销商 ID、账户 ID、账户状态 `StatusBadge`、更新时间 `tabular-nums`，下方 4 余额卡片 `.bucket-grid` 与 `.detail-hint` 保持不变），与结算/订单域其他详情抽屉对齐。

### 明确不纳入本次修复的观察项

- `/favicon.ico` 404（既有基线，与组件库迁移无关）
- 导出成功后不主动预置前端冷却（429 后进入倒计时，与 Issue #11 复测 O2 既定交互一致）
- 演示种子数据量（子树两层、调级/移线日志与回调 `resultSummaryJson` 为空等）

## 并行拆分判断与工作树策略

- **并行拆分判断**：本次共 2 项缺陷，改动文件分别位于 `commission/components/` 与 `settlement/components/`，100% 正交无共享状态或公共组件冲突，**可并行拆分为 2 个并发子任务**（低于 5 并发建议上限，不强行拆碎）。
- **工作树策略**：
  - **Wave 1（`B1`、`B2`）**：各开独立临时工作树与短生命周期分支，彻底隔离并发写入与 Git 索引锁竞争；合流完成后立即清理临时工作树与临时分支。
  - **Wave 2（`B3`）**：不开新工作树，在主工作树串行合流、执行基础范围验证并更新文档与质量台账。
- **难度分与智能体映射**：`4` 分 → `antigravity`；`3` 分 → `claude`；`2 / 1` 分 → `pi`。本次 2 个实现任务预估均为 4 分钟、难度 1 分，均 ≤ 10 分钟且无 4 分任务，无需再拆细。

## 子任务总表

### Wave 1：验收 Bug 并行修复（2 并发，独立工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 临时工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | B1 | 修复分润覆盖抽屉与试算链路窄组合输入框 padding 压缩 | 4 分钟 | 1 | `../ld-distro-dms-ep-bug-b1` / `fix/ep-bug-b1-override-input` | `pi` | [B1](2026-12-29-frontend-element-plus-bugfix-specs/B1-commission-input-group-padding.md) |
| [x] | B2 | 结算账户详情抽屉元数据区统一改为 `el-descriptions` | 4 分钟 | 1 | `../ld-distro-dms-ep-bug-b2` / `fix/ep-bug-b2-account-desc` | `pi` | [B2](2026-12-29-frontend-element-plus-bugfix-specs/B2-settlement-account-descriptions.md) |

### Wave 2：合流、基础范围验证与文档收尾（主任务串行，不开新工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 工作树 | 执行体 |
| --- | --- | --- | --- | --- | --- | --- |
| [x] | B3 | 合并 `B1`/`B2` 分支、清理临时工作树、运行基础范围前端验证 `make verify-frontend` 与静态零残留检查、更新 `docs/QUALITY_SCORE.md` 并归档计划至 `completed/` | 5 分钟 | 1 | 主工作树 | 主任务 |

## 基础范围测试策略（不要求全覆盖）

- `make verify-frontend`：覆盖 `frontend-admin` 的 `vue-tsc` 类型检查、Vitest（9 文件 55/55）与 Vite 生产构建，以及 `frontend-mobile` 的类型检查、H5 构建与微信小程序构建；
- 静态零残留复核：确认 `frontend-admin/src` 无 `.ant-`、`<a-` 或 `ant-design-vue` 残留；
- 不重跑全量后端单测（1205 项）或 317 项隔离环境全量集成回归。

## 主任务巡检台账与 25/30 分钟熔断治理协议

1. **派发即登记台账**：派发子任务时立即在下方「运行台账」登记 `dispatchId/sessionId`、工作树、分支、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检**：严禁派完就结束回合、严禁无超时死等；每 5 分钟定时核对所有在途子任务状态与已运行时长，直接在主任务对话内播报并同步写入下方「巡检日志」。
3. **第 25 分钟预警交接**：单任务运行满 25 分钟仍未完成时，主任务立即发送交接预警，要求子智能体停止新改动，并将已完成部分与剩余项写入对应 Spec 的「已完成记录」节。
4. **第 30 分钟硬熔断（停止 + 强制留痕 + 再拆细或提级重跑）**：
   - 运行满 30 分钟强制熔断停止；停止前要求智能体记录已经完成的工作（若未回报，由主任务根据工作树 `git diff` 与日志代为补全），便于后续识别已完成部分、不再重复执行；
   - 熔断后先尝试将剩余工作**再拆细**；**如果无法再拆细，则提高难度分升级对应智能体模型重跑**（`1/2 分 pi` → `3 分 claude` → `4 分 antigravity`）。

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | 委派智能体（难度） | startedAt | 状态 | 备注 / 产物 |
| --- | --- | --- | --- | --- | --- | --- |
| B1 | `ctx_a7b601046797` / `task_0762aaa41104` | `../ld-distro-dms/ep-bug-b1` / `seraphcxl8521/ep-bug-b1` | `pi`（1） | 2026-12-29 20:45 CST | Done | 提交 `c1ff6c2`；type-check 0，Vitest 55/55 |
| B2 | `ctx_630a4c5fa63e` / `task_8f342eb60f06` | `../ld-distro-dms/ep-bug-b2` / `seraphcxl8521/ep-bug-b2` | `pi`（1） | 2026-12-29 20:45 CST | Done | 提交 `cced9d5`；type-check 0，Vitest 55/55 |
| B3 | -（主任务） | 主工作树 / `feat/frontend-element-plus` | 主任务（1） | 2026-12-29 20:46 CST | Done | 合流 `314a1af`、`c8412af`；临时工作树与分支已清理；`make verify-frontend` exit 0；零残留 0 命中 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-29 20:45 CST | 派发登记 | B1 0m / B2 0m | 两个 `pi` worker 已就绪（`ctx_a7b601046797`、`ctx_630a4c5fa63e`） | 已登记台账，启动 5 分钟巡检 cron |
| 2026-12-29 20:46 CST | worker_done | B1 1m / B2 1m | B2 已提交 `cced9d5`（仅 `SettlementAccountDetailDrawer.vue` 与 B2 Spec），type-check 0、Vitest 55/55；B1 工作树已有 2 文件改动（各 +5 行 padding 覆写），仍在运行验证 | 登记 B2 Done，等待 B1 回报 |
| 2026-12-29 20:47 CST | worker_done / 进入 B3 | B1 2m / B2 2m | B1 已提交 `c1ff6c2`（`RuleOverrideSection.vue`、`RuleSimulatePanel.vue` 各 +5 行，B1 Spec），type-check 0、Vitest 55/55；B1/B2 均仅改 Spec 允许文件 | 合流 B1/B2 到 `feat/frontend-element-plus`，删除临时工作树与分支，执行 B3 验证与文档收尾，删除巡检 cron |

## 结果（完成时填写）

- **合流提交**：`314a1af`（Merge `ep-bug-b1`，含 `c1ff6c2`）、`c8412af`（Merge `ep-bug-b2`，含 `cced9d5`）；临时工作树 `../ld-distro-dms/ep-bug-b1`、`../ld-distro-dms/ep-bug-b2` 与分支 `seraphcxl8521/ep-bug-b1`、`seraphcxl8521/ep-bug-b2` 已删除。
- **基础范围验证**：`make verify-frontend` 退出码 0（frontend-admin `vue-tsc --noEmit` + Vitest 9 文件 55/55 + `vite build` built in 2.40s；frontend-mobile `vue-tsc --noEmit` + `build:h5` + `build:mp-weixin` DONE Build complete）；`rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src` 0 命中。
- **改动清单**：`RuleOverrideSection.vue` `.entry-row` +5 行 padding 覆写；`RuleSimulatePanel.vue` `.chain-row` +5 行同款覆写；`SettlementAccountDetailDrawer.vue` `.detail-meta` 网格替换为 `<el-descriptions :column="2" border size="small">` 并删除 4 个死样式（-49/+17 行）。
- **文档**：`docs/QUALITY_SCORE.md` 追加 Issue #13 验收 Bug 修复验证记录；本计划与 2 份 Spec 归档至 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix*`。
