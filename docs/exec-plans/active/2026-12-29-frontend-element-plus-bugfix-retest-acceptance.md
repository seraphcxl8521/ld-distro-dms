# frontend-admin Element Plus 迁移验收 Bug 修复独立集成复测计划（Issue #13 / PR #14）

- **状态**：Active（已确认，执行中）
- **创建日期**：2026-12-29
- **关联 Issue**：[#13 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus](https://github.com/seraphcxl8521/ld-distro-dms/issues/13)
- **关联 Draft PR**：[#14 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus (#13)](https://github.com/seraphcxl8521/ld-distro-dms/pull/14)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-element-plus`
- **验收分支**：`feat/frontend-element-plus`（基线提交 `7203e37`）
- **子任务 Spec 目录**：`docs/exec-plans/active/2026-12-29-frontend-element-plus-bugfix-retest-acceptance-specs/`
- **来源依据**：[Bug 修复计划](2026-12-29-frontend-element-plus-bugfix.md)（B1 `c1ff6c2`、B2 `cced9d5`，合流 `314a1af`、`c8412af`）与[首轮独立集成验收](../completed/2026-12-29-frontend-element-plus-acceptance.md)（317 项断言 316 PASS / 1 FAIL，2 项 Low）
- **关联文档**：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

## 复测目标与范围边界

对 2 项 Low 修复做独立闭环复测，并对相关页面做回归抽检，确认修复生效且无回归：

1. **Low-1 闭环**：`RuleOverrideSection.vue` 覆盖抽屉 `.entry-row` 的层级序号/等级序号 `el-input` 的 `el-input-group__prepend` / `__append` 计算内边距为 `0 10px`，内部输入区宽度可读；`RuleSimulatePanel.vue` `.chain-row` 的 `el-input-group__prepend` 同款紧凑内边距；分润规则编辑/试算/覆盖抽屉/明细/冲正核心链路回归正常。
2. **Low-2 闭环**：`SettlementAccountDetailDrawer.vue` 渲染 `el-descriptions`（4 个字段：分销商 ID、账户 ID、账户状态 `StatusBadge`、更新时间 `tabular-nums`），下方 4 张余额卡片 `.bucket-grid` 与 `.detail-hint` 保留且等宽；结算账户列表/流水/提现/打款回归正常。
3. **静态与门禁**：`frontend-admin/src` 零 Ant 残留；`make verify-frontend` 退出码 0。

- **独立验收原则**：`codex` 子任务**只验不改代码**，只输出结构化断言、实测证据与缺陷清单。
- **不纳入范围**：不重跑 317 项全量首轮验收、不重跑全量后端单测、不覆盖非 Chromium 浏览器与无障碍专项。

## 测试环境管理与防冲突红线

- **主任务独占环境管理**：隔离环境已由主任务在 A0 拉起并在 A3 销毁：
  - 隔离 MySQL：`127.0.0.1:18701`（容器 `ld-distro-dms-epacc-mysql`，Flyway V1 + `demo_seed.sql`）
  - 隔离 Redis：`127.0.0.1:18702`（容器 `ld-distro-dms-epacc-redis`）
  - 隔离后端 `dms-app`：`http://127.0.0.1:18703`
  - 隔离前端 `frontend-admin`：`http://127.0.0.1:18704`（Vite 代理 `/api` → `:18703`）
  - 临时凭据：`/private/tmp/dms-epacc/creds.env`（不入库）
- **子智能体环境禁令**：严禁 `docker`/`kill`/`pkill`/`make demo-up`/启停进程；严禁清库、修改核心演示账号/租户；浏览器使用独立无痕上下文；不开新工作树，只读执行；不运行 git（主任务统一提交文档）。

## 子任务总表

### Wave R1：只读独立复测（2 并发，只读，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估时长 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | R1.1 | 分润域 Low-1 闭环 + 分润核心回归（真实浏览器 DOM/样式实测） | 5–6 分钟 | 3 | 主工作树（只读） | `codex` | [R1.1](2026-12-29-frontend-element-plus-bugfix-retest-acceptance-specs/R1.1-commission-low1-retest.md) |
| [x] | R1.2 | 结算域 Low-2 闭环 + 结算/系统集成回归（真实浏览器 DOM 实测） | 5–6 分钟 | 3 | 主工作树（只读） | `codex` | [R1.2](2026-12-29-frontend-element-plus-bugfix-retest-acceptance-specs/R1.2-settlement-low2-retest.md) |

### Wave R2：静态门禁复测（主任务串行）

| 状态 | 编号 | 验收子任务名称 | 预估时长 | 难度 | 工作树 | 执行体 |
| --- | --- | --- | --- | --- | --- | --- |
| [ ] | R2 | 静态零残留复核与 `make verify-frontend` 门禁复跑 | 3 分钟 | 1 | 主工作树 | 主任务 |

### Wave R3：汇总判定、环境销毁与文档/PR 收尾（主任务独占）

- [ ] **R3**：汇总 R1.1–R2 断言与缺陷定级，输出 Passing/Failing 判定；更新 `docs/QUALITY_SCORE.md`、`AGENTS.md` 当前状态；归档计划与 Spec 至 `completed/`；销毁隔离环境并确认端口 18701–18704 清空；推送分支并更新 Draft PR #14 正文与评论。

## 主任务巡检台账与 25/30 分钟熔断治理协议

1. **派发即登记台账**：派发时立即在下方登记 `dispatchId/taskId`、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检**：核对在途子任务状态与已运行时长，写入「巡检日志」。
3. **第 25 分钟预警交接**：运行满 25 分钟未完成时发交接预警，要求把已完成部分写入对应 Spec「已完成记录」。
4. **第 30 分钟硬熔断**：满 30 分钟停止并留痕，再拆细或提级重跑。

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / taskId | 验收范围 | startedAt | 状态 | 断言统计 / 备注 |
| --- | --- | --- | --- | --- | --- |
| R0 | -（主任务独占） | 隔离环境搭建与基线探针 | 2026-12-29 20:55 CST | Done | 隔离 MySQL/Redis 容器、后端 18703、前端 18704 就绪，health 200，双端登录 code=0；临时凭据 `/private/tmp/dms-epacc/creds.env` |
| R1.1 | `ctx_208ae57a8f38` / `task_372ca057f7ab` | 分润域 Low-1 闭环 + 核心回归 | 2026-12-29 20:56 CST | Done | 30/30 PASS，0 FAIL，0 缺陷；entry-row 内宽 42px、padding 10px |
| R1.2 | `ctx_641f1065a840` / `task_d95ecdbd9cbe` | 结算域 Low-2 闭环 + 回归 | 2026-12-29 20:56 CST | Done | 45/45 PASS，0 FAIL，0 缺陷；el-descriptions 2 列带边框、4 项标签、无死样式 |
| R2 | -（主任务） | 静态零残留与前端门禁 | - | Pending | 待 R1 完成后执行 |
| R3 | -（主任务） | 汇总、清理、文档与 PR 评论 | - | Pending | 待 R2 完成后执行 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-29 20:55 CST | R0 完成 | - | 隔离环境 18701–18704 就绪，后端 health 200、前端 200，平台/租户登录 code=0 | 准备派发 R1.1/R1.2 |
| 2026-12-29 20:56 CST | 派发登记 | R1.1 0m / R1.2 0m | 两个 `codex` worker ready（`ctx_208ae57a8f38`、`ctx_641f1065a840`），隔离端口 18701–18704 全部 LISTEN | 已登记台账，启动 5 分钟巡检 cron |

## 结果（完成时填写）

- 待执行完成后补充最终判定、断言统计、缺陷清单、环境清理核验、文档与 PR 更新记录。
| 2026-12-29 20:58 CST | 定时巡检（cron，主任务对话） | R1.1 2.5m / R1.2 2.5m | 两者均 in_progress；R1.1 已产出 6 张截图（规则列表/编辑/覆盖抽屉/试算面板/试算结果/明细详情）与 `retest.mjs`，正在整理断言；R1.2 已写好 `run.mjs` 正在执行；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200；两份 Spec 尚未写入完成记录 | 继续；无 25m 预警（21:21） |
| 2026-12-29 20:59 CST | worker_done | R1.1 3m / R1.2 3m | R1.1 完成（30/30 PASS：`.entry-row`/`.chain-row` padding 10px，entry-row 内宽 42px、chain-row 82.06/55.8px，试算 500+200=700 分 ¥7.00，pageerror=0）；R1.2 运行中；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 登记 R1.1 Done，等待 R1.2 |
| 2026-12-29 21:00 CST | worker_done | R1.1 4m / R1.2 4m | R1.2 完成（45/45 PASS：`.el-descriptions` 数量 1、2 列带边框、4 项标签顺序正确、`.detail-meta` 等 DOM 0、4 张 294px 余额卡片保留；流水/提现/打款/配置/渠道/回调/账号/角色回归正常，零写请求，pageerror=0）；R1.1 已完成（30/30 PASS） | 登记 R1.2 Done，进入 Wave R2 |
