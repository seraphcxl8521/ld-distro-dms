# frontend-admin 验收缺陷修复实现计划（Issue #11 / PR #12）

- 状态：Active（待启动执行）
- 负责人：主协调者 + 委派智能体（Claude / Pi）
- 开始日期：2026-12-29
- 关联 Issue：[seraphcxl8521/ld-distro-dms#11](https://github.com/seraphcxl8521/ld-distro-dms/issues/11)
- 关联 Draft PR：[seraphcxl8521/ld-distro-dms#12](https://github.com/seraphcxl8521/ld-distro-dms/pull/12)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin`（Orca identity：`wt2:local:caa79052-a502-4979-a0c1-ca9687b180b6`）
- 主集成分支：`feat/frontend-admin-integration`
- 子任务 Spec 目录：`docs/exec-plans/active/specs/issue-11-bugfix/`
- 缺陷来源：[2026-12-29-frontend-admin-acceptance.md](../completed/2026-12-29-frontend-admin-acceptance.md)（独立集成验收报告，共 8 项缺陷：B1、M2、M3、M1、M4、L1、L2、L3）

## 目标

彻底修复独立集成验收暴露的全部 8 项缺陷（1 阻断 + 1 中高危 + 2 中危 + 1 中低危 + 3 低危），补充基础范围回归单测，确保 `make verify-frontend` 与相关后端定向单测全部通过，为二次复测转 Passing 做好准备。

## 编排策略与执行治理

- **两波次并行 DAG**：
  - **Wave F1（6 项全并行）**：基于当前主分支 `feat/frontend-admin-integration`，每项独立开设 Orca 子工作树与独立分支（文件级零冲突），按 **3–4 并发槽位滚动执行**。
  - **Wave F2（1 项串行合入与基础回归验证）**：回到主工作树合入全部 6 个修复分支、清理子工作树、补基础范围 Vitest 单测、执行前后端定向验证并修正文档行数偏差（不开新工作树）。
- **难度与智能体委派映射**：
  - 难度 `4` → `antigravity`（本次无 4 分任务）
  - 难度 `3` → `claude`
  - 难度 `2` / `1` → `pi`
- **主任务对话内 5 分钟巡检与 25/30 分钟熔断（强制执行）**：
  1. **派发即登记台账**：每派发一个子任务立即登记 `dispatchId/sessionId`、工作树/分支、`startedAt`（`date +%s`）与状态。
  2. **主任务对话内每 5 分钟巡检（不开独立 automation，严禁派完结束回合、严禁无超时死等）**：由主协调者在当前主任务对话内直接执行每 5 分钟巡检（禁止阻塞 shell `sleep`/watch 轮询吞掉 `worker_done` 唤醒），核对 `task-list`、`worker-show`、子工作树 `git status -s` 与真实已运行时长，并追加至「巡检日志」。
  3. **第 25 分钟预警交接 + 第 30 分钟硬熔断拆细**：运行满 25 分钟（或连续 2 次巡检无进展）发 `--interrupt` 要求智能体停止新改动并把已完成文件、已通过检查、未完成项与接续点写入对应 Spec 的「已完成记录」节；最多等 3 分钟，满 30 分钟无论是否回报，未写入则由主协调者读取 `worker-show` + `git diff --stat` 代记断点后执行 `worker-stop` 并二次拆细重派，跳过已完成部分。
- **全中文约束**：全部文档、Spec、commit message、代码注释与 PR 评论一律使用简体中文。

## 子任务总表与进度跟踪

### Wave F1：全缺陷并行修复（每项独立开 Orca 子工作树 + 独立分支，3–4 并发滚动）

| 状态 | 编号 | 对应缺陷 | 任务名称 | 预估 | 难度 | 子分支名 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | F1.1 | B1（阻断） | 修复 `demo_seed.sql` 分润规则 `levelRates` 结构并补种子单测 | 4m | 2 | `fix/admin-acc-b1-seed-rule` | `pi` | [F1.1](specs/issue-11-bugfix/F1.1-seed-rule-config.md) |
| [ ] | F1.2 | M2（中高危） | 修复 `TenantRoleFormDrawer.vue` 跨权限组勾选互相覆盖 | 5m | 3 | `fix/admin-acc-m2-role-checkbox` | `claude` | [F1.2](specs/issue-11-bugfix/F1.2-role-checkbox-group.md) |
| [ ] | F1.3 | M3 + L1 | 修复分销商子树面包屑被重置 + 统一等级术语与 `tabular-nums` | 5m | 2 | `fix/admin-acc-m3-distributor-ux` | `pi` | [F1.3](specs/issue-11-bugfix/F1.3-distributor-breadcrumb-and-tier.md) |
| [ ] | F1.4 | M1（中危） | 修复全仓 8 类单据 `ExportCsvButton` 实时读取当前候选筛选时间 | 6m | 3 | `fix/admin-acc-m1-export-query` | `claude` | [F1.4](specs/issue-11-bugfix/F1.4-export-live-query.md) |
| [ ] | F1.5 | M4 + L3 | 修复订单行/逆向单空态 `hasActiveFilters` 区分 + 清理 `download.ts` 旧路径 | 5m | 2 | `fix/admin-acc-m4-empty-and-cleanup` | `pi` | [F1.5](specs/issue-11-bugfix/F1.5-empty-state-and-download-cleanup.md) |
| [ ] | F1.6 | L2（低危） | 修复后端 `GET /users/{id}/mobile` 空手机号抛 500 问题并补单测 | 5m | 2 | `fix/admin-acc-l2-user-mobile-500` | `pi` | [F1.6](specs/issue-11-bugfix/F1.6-user-mobile-null-error.md) |

### Wave F2：合入、基础范围回归验证与文档同步（主工作树，串行，不开新工作树）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | F2.1 | 合入 Wave F1 全分支、清理子工作树、补基础单测、跑门禁并修文档偏差 | 6m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [F2.1](specs/issue-11-bugfix/F2.1-merge-regression-and-docs.md) |

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | startedAt（Unix 秒 / 本地时间） | 状态（running / done / stopped） | 备注 |
| --- | --- | --- | --- | --- | --- |
| _待派发时登记_ | - | - | - | - | - |

### 巡检日志（主任务对话内每 5 分钟巡检或唤醒时追加）

| 巡检时间 | 触发方式（主任务5分钟巡检 / worker_done / 人工） | 在途任务与已运行时长（分钟） | 核对结果（liveness / git 变更） | 处置动作（继续 / 25m 预警 / 30m 熔断） |
| --- | --- | --- | --- | --- |
| _待巡检时登记_ | - | - | - | - |

## 验证

- 命令或检查：
  - `make verify-frontend`
  - `mvn -pl dms-app,dms-tenant-iam test -Dtest=DemoSeedSqlTest,*User*Test`
- 预期结果：
  - 前端类型检查、基础范围 Vitest 回归单测、生产构建全部 0 报错；
  - 后端种子门禁与运营账号明文手机号空值处理单测全部通过。

## 结果（完成时填写）

- 实际结果：待执行
- 验证证据：待执行
- 遗留项：待执行
