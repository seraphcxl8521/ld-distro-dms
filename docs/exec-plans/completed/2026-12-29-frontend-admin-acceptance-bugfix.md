# frontend-admin 验收缺陷修复实现计划（Issue #11 / PR #12）

- 状态：Completed（2026-12-29 全部子任务完成并通过门禁，计划归档）
- 负责人：主协调者 + 委派智能体（Claude / Pi）
- 开始日期：2026-12-29
- 关联 Issue：[seraphcxl8521/ld-distro-dms#11](https://github.com/seraphcxl8521/ld-distro-dms/issues/11)
- 关联 Draft PR：[seraphcxl8521/ld-distro-dms#12](https://github.com/seraphcxl8521/ld-distro-dms/pull/12)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin`（Orca identity：`wt2:local:caa79052-a502-4979-a0c1-ca9687b180b6`）
- 主集成分支：`feat/frontend-admin-integration`
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-29-frontend-admin-acceptance-bugfix-specs/`
- 归档位置：`docs/exec-plans/completed/2026-12-29-frontend-admin-acceptance-bugfix.md`（Spec 随计划归档至 `docs/exec-plans/completed/2026-12-29-frontend-admin-acceptance-bugfix-specs/`）
- 缺陷来源：[2026-12-29-frontend-admin-acceptance.md](2026-12-29-frontend-admin-acceptance.md)（独立集成验收报告，共 8 项缺陷：B1、M2、M3、M1、M4、L1、L2、L3）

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
| [x] | F1.1 | B1（阻断） | 修复 `demo_seed.sql` 分润规则 `levelRates` 结构并补种子单测 | 4m | 2 | `fix/admin-acc-b1-seed-rule` | `pi` | [F1.1](2026-12-29-frontend-admin-acceptance-bugfix-specs/F1.1-seed-rule-config.md) |
| [x] | F1.2 | M2（中高危） | 修复 `TenantRoleFormDrawer.vue` 跨权限组勾选互相覆盖 | 5m | 3 | `fix/admin-acc-m2-role-checkbox` | `claude` | [F1.2](2026-12-29-frontend-admin-acceptance-bugfix-specs/F1.2-role-checkbox-group.md) |
| [x] | F1.3 | M3 + L1 | 修复分销商子树面包屑被重置 + 统一等级术语与 `tabular-nums` | 5m | 2 | `fix/admin-acc-m3-distributor-ux` | `pi` | [F1.3](2026-12-29-frontend-admin-acceptance-bugfix-specs/F1.3-distributor-breadcrumb-and-tier.md) |
| [x] | F1.4 | M1（中危） | 修复全仓 8 类单据 `ExportCsvButton` 实时读取当前候选筛选时间 | 6m | 3 | `fix/admin-acc-m1-export-query` | `claude` | [F1.4](2026-12-29-frontend-admin-acceptance-bugfix-specs/F1.4-export-live-query.md) |
| [x] | F1.5 | M4 + L3 | 修复订单行/逆向单空态 `hasActiveFilters` 区分 + 清理 `download.ts` 旧路径 | 5m | 2 | `fix/admin-acc-m4-empty-and-cleanup` | `pi` | [F1.5](2026-12-29-frontend-admin-acceptance-bugfix-specs/F1.5-empty-state-and-download-cleanup.md) |
| [x] | F1.6 | L2（低危） | 修复后端 `GET /users/{id}/mobile` 空手机号抛 500 问题并补单测 | 5m | 2 | `fix/admin-acc-l2-user-mobile-500` | `pi` | [F1.6](2026-12-29-frontend-admin-acceptance-bugfix-specs/F1.6-user-mobile-null-error.md) |

### Wave F2：合入、基础范围回归验证与文档同步（主工作树，串行，不开新工作树）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | F2.1 | 合入 Wave F1 全分支、清理子工作树、补基础单测、跑门禁并修文档偏差 | 6m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [F2.1](2026-12-29-frontend-admin-acceptance-bugfix-specs/F2.1-merge-regression-and-docs.md) |

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | startedAt（Unix 秒 / 本地时间） | 状态（running / done / stopped） | 备注 |
| --- | --- | --- | --- | --- | --- |
| F1.1 | ctx_45b4ab951683（task_838c2b608073） | `admin-acc-b1-seed-rule` / `fix/admin-acc-b1-seed-rule` | 1798520666 / 13:04:26 | done | pi；commit `507ac97`（规则 2001 JSON 改为 `levelRates` 对象 + `RuleConfigCodec` 解析单测），`DemoSeedSqlTest` 5/5；worker 以普通回复结束未发 worker_done，已核对输出与 diff 并补发消息 |
| F1.2 | ctx_55efc6d032bf（task_f39e64c54205） | `admin-acc-m2-role-checkbox` / `fix/admin-acc-m2-role-checkbox` | 1798520666 / 13:04:26 | done | claude；commit `7225189`（单一顶层 a-checkbox-group），type-check/build 零报错、vitest 39/39；13:05 完成 |
| F1.3 | ctx_1e018a235966（task_999d36fdf68b） | `admin-acc-m3-distributor-ux` / `fix/admin-acc-m3-distributor-ux` | 1798520666 / 13:04:26 | done | pi；commit `080e835`（trail 下钻追加/回填名称/截断回退，术语统一 + `.tabular-nums`），type-check/build 零报错、vitest 39/39；13:05 完成 |
| F1.4 | ctx_46affc25e07b（task_8c428cf09124） | `admin-acc-m1-export-query` / `fix/admin-acc-m1-export-query` | 1798520666 / 13:04:26 | done | claude；commit `fe03f24`（`DocumentFilterBar` 新增 `draft-change` 实时同步草稿，8 类单据页导出参数改读 `draftFilter`），type-check/build 零报错、vitest 39/39；13:08 完成 |
| F1.5 | ctx_b51ef14beaad（task_1dcd3e19f954） | `admin-acc-m4-empty-and-cleanup` / `fix/admin-acc-m4-empty-and-cleanup` | 1798520708 / 13:05:08 | done | pi；commit `5934f62`（空态按 `hasActiveFilters` 区分 + 一键重置，删除 `download.ts` 旧 `exportCsvBlob` 及参数类型），type-check/test 39/39/build 通过；13:06 完成 |
| F1.6 | ctx_c1733a862791（task_2f7be1b7b96c） | `admin-acc-l2-user-mobile-500` / `fix/admin-acc-l2-user-mobile-500` | 1798520721 / 13:05:21 | done | pi；commit `2905e56`（`decryptUserMobile` 对 null/blank 抛 `UNPROCESSABLE_ENTITY` 42200/422，保留 FAIL 审计，新增 1 条单测），`mvn -pl dms-tenant-iam -am test` 147/147；13:06 完成 |
| F2.1 | ctx_7851836e2302（task_87d8f928a7bd） | 主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin` / `feat/frontend-admin-integration` | 1798521155 / 13:12:35（任务执行 1798521217 / 13:13:37 开始，1798521379 / 13:16:19 结束） | done | pi；Wave F1 六分支已全部合入（合并提交 `0117e72`~`335bf0f`），子工作树与临时分支已 `orca worktree rm --delete-branch` 清理；F2.1 补 `rolePermission.ts`/`distributorTrail.ts`/`documentExport.ts` 纯函数与 16 项 Vitest 单测并由组件/8 类单据页复用；修正 `QUALITY_SCORE.md` 演示种子行数为流水 18/提现 3/打款 2；`pnpm type-check && test && build` 9 文件 55/55、`make verify-frontend` 退出码 0、后定向单测 33/33；代码提交 `1abae57`，文档收口随后提交 |

### 巡检日志（主任务对话内每 5 分钟巡检或唤醒时追加）

| 巡检时间 | 触发方式（主任务5分钟巡检 / worker_done / 人工） | 在途任务与已运行时长（分钟） | 核对结果（liveness / git 变更） | 处置动作（继续 / 25m 预警 / 30m 熔断） |
| --- | --- | --- | --- | --- |
| 13:04:26（epoch 1798520666） | 派发登记（主任务） | F1.1–F1.4 0m | 4 个 Orca 子工作树已从 `b85a0b0` 基于 `feat/frontend-admin-integration` 创建并离线预装前端依赖；F1.1–F1.4 四个 worker 全部 start ready | 继续；F1.5/F1.6 待槽位滚动派发 |
| 13:05:08（epoch 1798520708） | worker_done 唤醒（F1.2） | F1.1 0.7m / F1.3 0.7m / F1.4 0.7m / F1.5 0m | F1.2 完成：commit `7225189`，单一顶层 `a-checkbox-group` 包裹全部分组容器，改动 1 文件 +27/-17，无未提交改动；type-check、build 零报错、vitest 39/39 通过（未做浏览器真实交互验证）；F1.5 派发即 ready | 继续；滚动派发 F1.5；无 25m 预警 |
| 13:05:21（epoch 1798520721） | worker_done 唤醒（F1.3） | F1.1 0.9m / F1.4 0.9m / F1.5 0.2m / F1.6 0m | F1.3 完成：commit `080e835`，3 文件 +12/-5，无未提交改动；`loadDetail` 命中已有 trail 节点只回填名称、未命中才初始化为单节点；`handleTrailClick` 先 `slice` 再 `resetState`；type-check/build 零报错、vitest 39/39；F1.6 派发即 ready | 继续；无 25m 预警 |
| 13:05:46（epoch 1798520746） | escalation 唤醒（F1.1 finished） | F1.4 1.3m / F1.5 0.6m / F1.6 0.4m | F1.1 worker 正常结束但未发 `worker_done`（因子任务提示词误写“用普通方式结束”）；核对 `worker-read` 输出与提交 `507ac97`：`demo_seed.sql` 规则 2001 改为 `{"strategyType":"MULTI_LEVEL_RATE","calculationMode":"RATE_BPS","levelRates":{"1":500,"2":200}}`，`DemoSeedSqlTest` 新增解析断言 5/5 通过；worktree 无未提交改动。已发消息要求其补 `worker_done`；后续子任务提示词改回要求以 worker_done 回报 | 继续；无 25m 预警 |
| 13:06:41（epoch 1798520801） | worker_done 唤醒（F1.5、F1.6） | F1.4 2.25m（13:04:26 派发） | F1.5 完成：commit `5934f62`，3 文件 +126/-72，`OrderItemListView`/`ReverseOrderListView` 空态按 `hasActiveFilters` 区分（`filterResetKey` 重置筛选栏），`download.ts` 删除未被生产调用的 `exportCsvBlob`/`ExportCsvBlobOptions`（`api/http.ts` 同名导出保留）；F1.6 完成：commit `2905e56`，`TenantUserService.decryptUserMobile` 空手机号抛 422 并记 FAIL 审计，新增单测通过；两者 worktree 均无未提交改动；F1.4 `ctx_46affc25e07b` 仍 working，已改 `DocumentFilterBar.vue`/`OrderListView.vue`/`OrderItemListView.vue`/`ReverseOrderListView.vue` 未提交 | 继续；等待 F1.4；无 25m 预警 |
| 13:08:11（epoch 1798520891） | worker_done 唤醒（F1.4） | 0m（Wave F1 全部完成） | F1.4 完成：commit `fe03f24`，9 文件 +116/-67，无未提交改动；`DocumentFilterBar` 以 `watch([timeField, sortBy, sortDir, range], ... { immediate: true })` 发 `draft-change`，8 个单据页均绑定 `@draft-change` 并从 `draftFilter` 构建 `exportParams`，`SettlementLedgerListView` 移除旧 `:from`/`:to` 绑定；type-check、build、vitest 39/39 通过。Wave F1 六项全部完成 | 进入 Wave F2：主工作树串行合入与验证 |
| 13:12:35（epoch 1798521155） | 合入完成 + 派发 F2.1（主任务） | F2.1 0m | 主工作树串行 `--no-ff` 合入 `fix/admin-acc-b1-seed-rule`/`m2-role-checkbox`/`m3-distributor-ux`/`m1-export-query`/`m4-empty-and-cleanup`/`l2-user-mobile-500` 全部无冲突（`OrderItemListView.vue`/`ReverseOrderListView.vue` 合并后 F1.4 的 `draftFilter` 导出绑定与 F1.5 的 `hasActiveFilters` 空态及 `filterResetKey` 均完整保留）；6 个 Orca 子工作树 `orca worktree rm --delete-branch` 全部返回 removed/branchDeleted=true，`git worktree list` 仅剩 main 与主工作树；F2.1 `ctx_7851836e2302` 派发即 ready | 继续；Wave F2 串行执行中；无 25m 预警 |
| 13:12:59（epoch 1798521179） | 定时巡检（cron，主任务对话） | F2.1 0.4m（13:12:35 派发） | F1.1–F1.6 全部 completed；F2.1 `ctx_7851836e2302` state=ready、liveness=live、activity=working、lastActivity just now；主工作树 `git status -s` 干净，HEAD `9ee4d0a` | 继续；无 25m 预警 |
| 13:17:47（epoch 1798521467） | 定时巡检（cron，主任务对话） | F2.1 5.2m | F2.1 `ctx_7851836e2302` state=ready、liveness=live、activity=working、lastActivity just now；主工作树已新增提交 `1abae57`（抽取纯逻辑并补跨权限组/面包屑/导出草稿回归单测），当前未提交改动为 `QUALITY_SCORE.md`、执行计划与 F1.1–F2.1 各 Spec 的已完成记录及归档实现计划修订，正在收尾文档 | 继续；无 25m 预警 |
| 13:19:30（epoch 1798521570） | worker_done 唤醒（F2.1）+ 主任务终验 | 0m（全部任务 completed） | F2.1 `worker_done` 成功回报，14 条 Orca task 全部 completed；主工作树 `git status -s` 干净，HEAD `a804231`；协调者独立复跑 `make verify-frontend` 退出码 0（Vitest 9 文件 55/55，双端构建成功）与 JDK 21 后端定向单测退出码 0（`TenantUserServiceTest` 18 + `TenantUserControllerTest` 10 + `DemoSeedSqlTest` 5 = 33/33，BUILD SUCCESS）；无残留子工作树/临时分支 | 终止巡检定时任务；更新计划状态为 Completed 并归档到 `docs/exec-plans/completed/` |

## 验证

- 命令或检查：
  - `make verify-frontend`
  - `mvn -pl dms-app,dms-tenant-iam test -Dtest=DemoSeedSqlTest,*User*Test`
- 预期结果：
  - 前端类型检查、基础范围 Vitest 回归单测、生产构建全部 0 报错；
  - 后端种子门禁与运营账号明文手机号空值处理单测全部通过。

## 结果（完成时填写）

- 实际结果：已完成 Wave F2.1（主工作树串行合入后基础回归与文档同步）。Wave F1 六分支已由前置合入并清理子工作树，本任务未重复 merge；新增 3 个无 DOM 依赖纯函数与 3 个 Vitest 单测文件（共 16 项），组件/8 类单据页改为复用纯函数；修正 `docs/QUALITY_SCORE.md` 与 `docs/exec-plans/completed/2026-12-28-frontend-admin-implementation.md` 中演示种子行数偏差为 `stl_ledger_entry` 18 行、`stl_withdrawal_request` 3 行（WD20260001/2/3）、`stl_payout_order` 2 行。
- 协调者终验证据（13:19，独立复跑）：`make verify-frontend` 退出码 0（frontend-admin `pnpm type-check` + Vitest **9 文件 55/55** + `vite build` 成功；frontend-mobile `type-check` + `build:h5` + `build:mp-weixin` 成功）；`JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -pl dms-app,dms-tenant-iam -am test -Dtest=DemoSeedSqlTest,'*User*Test' -Dsurefire.failIfNoSpecifiedTests=false` 退出码 0，BUILD SUCCESS（`TenantUserServiceTest` 18/18 + `TenantUserControllerTest` 10/10 + `DemoSeedSqlTest` 5/5，合计 **33/33**）。
- 验证证据：
  - `cd frontend-admin && pnpm type-check && pnpm test && pnpm build` 退出码 0：vue-tsc 0 报错；Vitest 9 文件 55/55（新增 rolePermission 5 + distributorTrail 5 + documentExport 6）；vite build 成功。
  - `make verify-frontend` 退出码 0：frontend-admin `pnpm install` + type-check + Vitest 55/55 + build；frontend-mobile `pnpm install` + type-check + `build:h5` + `build:mp-weixin` 全部成功。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app,dms-tenant-iam -am test -Dtest=DemoSeedSqlTest,'*User*Test' -Dsurefire.failIfNoSpecifiedTests=false` 退出码 0，BUILD SUCCESS：dms-tenant-iam `TenantUserServiceTest` 18/18、dms-app `TenantUserControllerTest` 10/10 + `DemoSeedSqlTest` 5/5，合计 33/33 PASS。
- 遗留项：未新增真实浏览器 E2E 重测与真实 MySQL/Redis 集成复跑（由已有自动化与历史验收覆盖）；未新增任何前端依赖（无 `@vue/test-utils` / jsdom），组件交互行为由纯函数单测与 type-check/build 覆盖；未 push、未建 PR。
