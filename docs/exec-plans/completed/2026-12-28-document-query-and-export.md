# 业务单据时间字段补齐、统一查询与双通道受控导出执行计划

- 状态：Completed
- 负责人：协调智能体（Orca Orchestration）
- 开始日期：2026-12-28
- 关联 Issue：[GitHub Issue #9](https://github.com/seraphcxl8521/ld-distro-dms/issues/9)
- 关联设计文档：[013-document-query-time-fields-and-controlled-export.md](../../design-docs/013-document-query-time-fields-and-controlled-export.md)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export`
- 主分支：`feat/document-query-csv-export`（基线 `09b6438`）
- 子工作树规划：
  - `t1-schema-time`（阶段 1，T1）
  - `t2-common-export`（阶段 1，T2）
  - `lane-order`（阶段 2，T4a / T4b / T4c）
  - `lane-commission`（阶段 2，T5a / T5b）
  - `lane-settlement`（阶段 2，T6a / T6b / T6c）
- Draft PR：[PR #10](https://github.com/seraphcxl8521/ld-distro-dms/pull/10)
- 子任务规格目录：`docs/exec-plans/completed/2026-12-28-document-query-and-export-specs/`（含各子任务独立 spec）

## 目标

按照 Issue #9 与 `013` 设计决策，完成 8 类核心业务单据的业务时间字段补齐、开放回调可选时间扩展、全仓统一 `timeField`/`from`/`to`/`sortBy`/`sortDir` 查询白名单、订单行与打款执行单独立列表接口，以及租户端（10,000 行 / 10s 限流）与分销商端（2,000 行 / 60s 限流）同步流式 UTF-8 BOM CSV 受控导出与审计日志。

## 背景与约束

- 未上线阶段，Schema 变更直接合入 `V1__init_schema.sql` 并重生成 `docs/generated/db-schema.md`。
- 严格遵守模块边界（0 跨模块直查表、0 `${...}` SQL 拼接）与 [SECURITY.md](../../SECURITY.md) 第 5 节红线。
- 全部文档、Git Commit、PR 与评论均使用中文。
- 每 5 分钟巡检活跃子任务进度；单任务运行约 30 分钟仍未完成时，先要求智能体记录已完成与剩余工作再停止并拆细。

## 范围与非目标

- **范围**：数据库 Schema、演示种子、`dms-common`、`dms-order`、`dms-integration`、`dms-commission`、`dms-settlement`、`dms-app` 与全量单测/真实 MySQL+Redis 集成测试及文档更新。
- **非目标**：运维回调日志/移线调级日志/分销商主数据导出；平台超管跨租户导出；前端 UI 页面（`frontend-admin` / `frontend-mobile` 留待后续迭代）。

## 步骤与子任务追踪

### 阶段 1：公共底座

- [x] **T1**（`pi`，难度 2，~5 分钟，子工作树 `t1-schema-time`）：更新 `V1__init_schema.sql` 补齐业务时间列及复合索引，运行 `make generate-db-schema` 并通过 Schema 门禁测试（commit `3088a9f`，已合入主分支）
- [x] **T2**（`claude`，难度 3，~6 分钟，子工作树 `t2-common-export`）：`dms-common` 新增 `SortDir`、`ExportTimeWindow`、`SafeCsvWriter`、`ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED(42219)`、导出审计事件与单元测试（62/62 通过，commit `5349a57`，已合入主分支）
- [x] **T3**（`claude`，难度 3，~5 分钟，主工作树）：合入 T1/T2 后，在 `dms-app` 实现 `ExportRateLimiter`、`CsvExportExecutor`、`GlobalExceptionHandler` 适配与单元测试（25/25 专项、336/336 `dms-app` 全量通过，commit `f1e5a7b`）

### 阶段 2：三大业务域并行

- [x] **T4a**（`claude`，难度 3，~6 分钟，子工作树 `lane-order`）：`dms-integration` & `dms-order` 开放回调可选时间扩展与 `paid_at`/`shipped_at`/`closed_at`/`applied_at` 落库 + 单测（117+74+338 通过，commit `41d1a80`）
- [x] **T4b**（`claude`，难度 3，~6 分钟，复用 `lane-order`）：`dms-order` 订单/逆向单 `timeField`/`sortBy`/`sortDir` 查询增强 + 租户/分销商订单行独立分页查询 + 单测（105+36 通过，commit `b4e5b47`）
- [x] **T4c**（`pi`，难度 2，~5 分钟，复用 `lane-order`）：订单/订单行/逆向单流式 CSV 导出（租户 3 + 分销商 2）与 Controller 单测（176 项通过，commit `6181616`，泳道 A 已合入主分支）
- [x] **T5a**（`claude`，难度 3，~6 分钟，子工作树 `lane-commission`）：`dms-commission` 落库 `reversed_at` + 查询参数统一（`timeField`/`from`/`to`/`sortBy`/`sortDir`）+ 单测（197+338 通过，commit `04a229f`）
- [x] **T5b**（`pi`，难度 2，~5 分钟，复用 `lane-commission`）：正向分润与冲正流水双端流式 CSV 导出（租户 2 + 分销商 2）与 Controller 单测（40 项通过，commit `2be0f27`，泳道 B 已合入主分支）
- [x] **T6a**（`pi`，难度 2，~5 分钟，子工作树 `lane-settlement`）：`dms-settlement` 提现 `paid_at`/`terminated_at` 与打款 `failed_at` 落库 + 单测（107/107 通过，commit `a4d87ae`）
- [x] **T6b**（`claude`，难度 3，~6 分钟，复用 `lane-settlement`）：`dms-settlement` 流水/提现单 `timeField`/`sortBy`/`sortDir` 增强 + 租户端打款执行单独立分页查询 + 单测（62+34 通过，commit `bde7205`）
- [x] **T6c**（`pi`，难度 2，~5 分钟，复用 `lane-settlement`）：资金流水/提现单/打款单流式 CSV 导出（租户 3 + 分销商 2）与 Controller 单测（40/40 通过，commit `03f3c09`，泳道 C 已合入主分支）

### 阶段 3：联调回归与收口

- [x] **T7a**（`pi`，难度 2，~4 分钟，主工作树；原 T7 超时熔断拆细，交接见 `handoff-t7.md`）：落地分销商 `ACTIVE` 状态准入拦截与单测，并确保本地 MySQL/Redis 已按最新 Schema 就绪（35+7 通过，commit `67d4485`）
- [x] **T7b-1**（`claude`，难度 3，~5 分钟，子工作树 `t7b-1-time-query`；原 T7b 拆细）：编写并运行 `DocumentTimeQueryMysqlRedisIntegrationTest`（2/2 通过，无联调 Bug，commit `1f11d8e`，已合入主分支）
- [x] **T7b-2**（`claude`，难度 3，~5 分钟，子工作树 `t7b-2-export-security`；原 T7b 拆细）：编写并运行 `DocumentExportSecurityMysqlRedisIntegrationTest`（2/2 通过，无联调 Bug，commit `9f496e8`，已合入主分支）
- [x] **T8**（`pi`，难度 2，~5 分钟，主工作树）：运行 `make generate-db-schema`、`make verify-backend` 与 `make verify-integration`，更新 `QUALITY_SCORE.md` / `AGENTS.md` / `PLANS.md` 并归档计划（推送与 Draft PR #10 更新由协调者统一执行）

## 验证

- 命令或检查：`make generate-db-schema`、`make verify-backend`、`make verify-integration`
- 预期结果：Schema 无漂移，全量单测与集成测试 100% 通过，源码静态架构守卫 0 违规

## 风险与回退

- 分润查询参数从 `createdFrom`/`createdTo`/`sortOrder` 统一为 `timeField`/`from`/`to`/`sortBy`/`sortDir` 时，需同步更新既有分润单测与集成测试。
- 并行子工作树合并如遇公共文件冲突，优先以 `T3` 基线与模块边界裁决；任何未验收提交不合入 `main`。

## 结果（完成时填写）

- 实际结果：已完成 Issue #9 与 `013` 设计的全部后端与数据库落地：8 类核心单据补齐业务时间字段与复合索引，开放回调支持可选业务时间，全仓列表/导出统一 `timeField`/`from`/`to`/`sortBy`/`sortDir` 白名单，订单行与打款执行单新增独立分页查询，租户端（10,000 行 / 10s 限流）与分销商端（2,000 行 / 60s 限流）同步流式 UTF-8 BOM CSV 受控导出（93 天时间窗、超限预检 `422`/`42219`、`429` + `Retry-After`、PII 脱敏、RFC-4180 与防公式注入、结构化导出审计日志），并补充分销商 `ACTIVE` 准入拦截；全量后端单测与真实 MySQL/Redis 集成测试全绿，文档已同步归档。
- 验证证据：
  - `make generate-db-schema`：`Generated docs/generated/db-schema.md with 26 tables (sha256=c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592)`，`git diff docs/generated/db-schema.md` 无漂移（0 行变更）；
  - `make verify-backend`（JDK 21）：`BUILD SUCCESS`，**1205/1205** 通过（0 failures/errors/skipped）——`dms-common` 62 + `dms-tenant-iam` 146 + `dms-distributor` 110 + `dms-order` 128 + `dms-commission` 197 + `dms-settlement` 119 + `dms-integration` 74 + `dms-app` 369；
  - `make verify-integration`（本地 `.env` + 真实 MySQL 8.0.46 + Redis 7）：`BUILD SUCCESS`，**38/38** 通过（0 failures/errors/skipped）——`DocumentTimeQueryMysqlRedisIntegrationTest` 2 + `DocumentExportSecurityMysqlRedisIntegrationTest` 2 + `OrderMysqlRedisIntegrationTest` 5 + `IamMysqlRedisIntegrationTest` 2 + `DistributorMysqlRedisIntegrationTest` 7 + `MysqlRuntimeIntegrationTest` 3 + `SettlementPayoutMysqlRedisIntegrationTest` 4 + `CommissionOutboxMysqlRedisIntegrationTest` 4 + `SettlementLedgerMysqlRedisIntegrationTest` 4 + `IntegrationMysqlRedisIntegrationTest` 5。
- 与计划的偏差：原 T7 运行约 30 分钟仍处于方案调研阶段，触发超时熔断并拆细为 `T7a`（分销商 `ACTIVE` 准入拦截 + 本地 MySQL/Redis 环境就绪）与 `T7b-1`/`T7b-2`（业务时间落库与统一查询集成测试、受控导出安全与限流集成测试，原 `T7b` 再拆细为两路并行），均已合入主分支；本次 T8 按要求只做本地门禁与文档归档，不 push、不修改 Draft PR #10，由协调者统一推送与更新 Draft PR。
- 遗留技术债：无新增阻断/高危/中危缺陷；前端 UI 页面（`frontend-admin` / `frontend-mobile`）按设计属于非目标，留待后续迭代对接；生产备份恢复演练与真实浏览器 E2E 仍为 `Not measured`。
