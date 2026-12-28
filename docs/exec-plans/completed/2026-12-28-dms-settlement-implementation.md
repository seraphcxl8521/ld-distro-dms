# dms-settlement 模块实现与集成验收执行计划

- 状态：Completed
- 负责人：Orchestration Coordinator（委派 `pi` / `claude` / `antigravity` 按 DAG 并行执行）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[core-business-flows.md](../../product-specs/core-business-flows.md)、[SECURITY.md](../../SECURITY.md)、[001-modular-monolith-and-module-boundaries.md](../../design-docs/001-modular-monolith-and-module-boundaries.md)、[003-order-item-commission-and-negative-balance-reversal.md](../../design-docs/003-order-item-commission-and-negative-balance-reversal.md)、[005-database-schema-design.md](../../design-docs/005-database-schema-design.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[011-settlement-ledger-withdrawal-and-payout-flow.md](../../design-docs/011-settlement-ledger-withdrawal-and-payout-flow.md)

## 目标

按照设计文档 `011` 完成 `dms-settlement` 结算账户、四桶分账本与逆向冲正引擎、人工核销与清退守卫、提现审批、两阶段非事务打款编排、ShedLock 超时查单与双端 REST API，并通过真实 MySQL/Redis 集成测试与全量 `make verify` / `make verify-integration` 门禁验收。

## 背景与约束

- `dms-settlement` 仅单向依赖 `dms-common`、`dms-tenant-iam`（`TenantQueryFacade`）与 `dms-distributor`（`DistributorStatusFacade`），严禁依赖 `dms-commission`、`dms-order` 或 `dms-integration`。
- `V1__init_schema.sql` 仅允许在 `stl_ledger_entry.biz_type` 注释中追加 `MANUAL_CLEARANCE`，并同步执行 `make generate-db-schema` 更新 `docs/generated/db-schema.md`，确保 `SchemaGateTest` 零漂移。
- 严禁在 `@Transactional` 内发起同步外部 HTTP 打款/查单请求；资金并发变更采用 Redisson 分布式锁 + `stl_account.version` 乐观锁双重保护，冲突返回 `409 Conflict`。
- `@Scheduled` 定时任务集中声明在 `dms-app`（满足 `SourceArchitectureGuardTest`）。
- 金额统一使用 `BIGINT`（分）与 `Money` 值对象；SQL 100% 参数化，严禁 `${...}`。
- 编排与熔断纪律：每 5 分钟巡检一次活跃子任务；若任一子任务运行时长接近 30 分钟，先要求其记录已完成工作与剩余项至下方断点区，再停止并二次拆细重派，避免重复执行。

## 范围与非目标

- **范围**：
  - `dms-common`：`ErrorCode` 新增结算域 `42210`–`42216` 及 `ErrorCodeTest`。
  - `dms-settlement`：4 张表 Entity/Mapper、领域枚举、账户锁与幂等建户/止付、四桶账本与冲正引擎、人工核销、提现费率与收款 PII 编解码、提现申请/审批/驳回/终止、两阶段非事务打款编排与超时查单收敛、双端只读查询服务、`SettlementAccountFacadeImpl` 与 `PayoutChannelPort` SPI。
  - `dms-app`：升级 `DistributorWiringConfig` 清退守卫、默认 Fail-Closed + 非生产可控模拟 `PayoutChannelPort` 装配、双端 Controller（含 `payee-plaintext` `PII_DECRYPT` 与审计日志）、`PayoutQueryScheduler`（ShedLock）、两套真实 MySQL/Redis 集成测试。
- **非目标**：
  - 不实现 `/api/open/v1/**` 外部回调与真实微信/支付宝/银行 SDK（归属 `dms-integration`）。
  - 不实现 `dms-commission` 持久化与通用 Outbox Poller。
  - 不新增 CSV 导出端点。

## 步骤与并行编排（DAG）

- [x] **S1**（阶段 0｜难度 2｜5m｜`pi`）：基础契约、错误码、依赖、DDL 注释与持久层骨架（已完成，耗时 ~2m，`ErrorCodeTest` 3/3 + `SchemaGateTest` + `SourceArchitectureGuardTest` 14/14 通过）
- [x] **S2**（阶段 1 并行｜依赖 S1｜难度 2｜5m｜`pi`）：账户锁工具、幂等建户、账户止付/解冻与 `SettlementAccountFacadeImpl`（已完成，耗时 ~3m，15/15 单测通过）
- [x] **S3**（阶段 1 并行｜依赖 S1｜难度 3｜6m｜`claude`）：四桶账本与逆向冲正核心引擎（`SettlementLedgerService`）（已完成，耗时 ~6m，15/15 单测通过）
- [x] **S5**（阶段 1 并行｜依赖 S1｜难度 2｜5m｜`pi`）：提现费率计算器与收款 PII 编解码脱敏器（已完成，耗时 ~2m，15/15 单测通过）
- [x] **S8**（阶段 1 并行｜依赖 S1｜难度 2｜5m｜`pi`）：双端只读查询服务（`TenantSettlementQueryService`、`DistributorSettlementQueryService`）（已完成，耗时 ~2.5m，20/20 单测通过）
- [x] **S4**（阶段 2 并行｜依赖 S2,S3｜难度 2｜5m｜`pi`）：人工核销服务（`ManualClearanceService`）与 `DistributorWiringConfig` 清退守卫升级（已完成，耗时 ~2m，13/13 单测通过）
- [x] **S6**（阶段 2 并行｜依赖 S2,S5｜难度 3｜6m｜`claude`）：提现申请/审批/驳回/终止服务（`WithdrawalRequestService`）（已完成，耗时 ~10m，24/24 单测通过）
- [x] **S9**（阶段 2 并行｜依赖 S1｜难度 2｜5m｜`pi`）：`dms-app` 默认 `PayoutChannelPort`（Fail-Closed + 非生产模拟开关 + 生产 Fail-Fast）（已完成，耗时 ~1.5m，6/6 单测通过）
- [x] **S7**（阶段 3｜依赖 S2,S6｜难度 4｜7m｜`antigravity`）：两阶段非事务打款编排与超时/滞留 `INIT` 查单收敛（`PayoutExecutionService`）（已完成，耗时 ~4.5m，11/11 单测通过，`dms-settlement` 当时全量 105/105 通过；后续 D1 修复增补 2 项 PII 回归测试，最终 107/107，见验收计划 R1）
- [x] **S10a**（阶段 4 并行｜依赖 S6,S7,S8｜难度 2｜5m｜`pi`）：分销商端 `DistributorSettlementController` 及 WebMvc 单测（已完成，耗时 ~3m，8/8 单测通过）
- [x] **S10b**（阶段 4 并行｜依赖 S2,S4,S6,S7,S8｜难度 2｜6m｜`pi`）：租户端 `TenantSettlementController`（含 `payee-plaintext` 审计）及 WebMvc 单测（已完成，耗时 ~3m，16/16 单测通过）
- [x] **S10c**（阶段 4 并行｜依赖 S7,S9｜难度 2｜4m｜`pi`）：`dms-app` `PayoutQueryScheduler`（ShedLock）及单测（已完成，耗时 ~1m，9/9 单测+架构守卫通过）
- [x] **S11a**（阶段 5 并行｜依赖 S4,S10a,S10b｜难度 3｜6m｜`claude`）：`SettlementLedgerMysqlRedisIntegrationTest`（已完成，耗时 ~24m，4/4 真实 MySQL+Redis 集成测试通过）
- [x] **S11b**（阶段 5 并行｜依赖 S10a,S10b,S10c｜难度 3｜7m｜`claude`）：`SettlementPayoutMysqlRedisIntegrationTest`（已完成，耗时 ~20m，4/4 真实 MySQL+Redis 集成测试通过）
- [x] **S12**（阶段 6｜依赖 S11a,S11b｜难度 1｜5m｜`pi`）：全量 `make verify` + `make verify-integration`、更新文档与计划归档（已完成，`make verify` 最终 824/824（初始 822/822，D1 修复增补 2 项回归后转 824/824）+ 双端前端构建，`make verify-integration` 25/25，0 漂移）

## 子任务断点记录区（如遇超时熔断时由子任务或协调者登记）

（暂无）

## 验证

- 命令或检查：
  - 各子任务定向 `mvn -pl <module> -Dtest=<Tests> test`
  - 集成测试：`make verify-integration`
  - 全量门禁：`make verify`
- 预期结果：全部单测、`SourceArchitectureGuardTest`、`SchemaGateTest`、前端双端构建与真实 MySQL/Redis 集成测试 100% 通过。

## 风险与回退

- 同阶段并行任务按文件所有权严格隔离；若出现编译签名偏差由协调者定向修复。
- 任一子任务运行接近 30 分钟未收敛时，先要求 worker 汇报已完成工作并登记至断点区，再停止并二次拆细，不回滚已完成且通过单测的代码。

## 结果（完成时填写）

- 实际结果：`dms-settlement` 全部 S1–S12 完成并归档。`make verify` 与 `make verify-integration` 两项全量门禁 100% 通过；权威文档（`AGENTS.md`、`ARCHITECTURE.md`、`docs/QUALITY_SCORE.md`、`docs/PLANS.md`）已同步更新，执行计划归档至 `docs/exec-plans/completed/2026-12-28-dms-settlement-implementation.md`。
- 验证证据：
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify` exit 0
    - `generate-db-schema`：26 tables，`sha256=cada59d940687334345aee3358bb92348ed8c0aff7f3e96ec12d482d1a32b422`，`SchemaGateTest` 0 漂移
    - 后端 JUnit 5：824/824（`dms-common` 38、`dms-tenant-iam` 146、`dms-distributor` 109、`dms-order` 110、`dms-commission` 98、`dms-settlement` 107、`dms-app` 216；0 failures/errors/skipped；`SourceArchitectureGuardTest` 4/4；D1 修复后最终口径，初始实现阶段为 822/822、`dms-settlement` 105）
    - 双端前端：`frontend-admin`（vue-tsc + vite build，3266 modules）与 `frontend-mobile`（type-check + build:h5 + build:mp-weixin）全部通过
  - `make verify-integration`（临时加载主仓库 `.env`，测试后已删除，未提交）exit 0
    - 真实 MySQL 8.0.46 + Redis 7：25/25（`OrderMysqlRedisIntegrationTest` 5/5、`IamMysqlRedisIntegrationTest` 2/2、`DistributorMysqlRedisIntegrationTest` 7/7、`MysqlRuntimeIntegrationTest` 3/3、`SettlementPayoutMysqlRedisIntegrationTest` 4/4、`SettlementLedgerMysqlRedisIntegrationTest` 4/4）
  - `git status --short` 确认无 `.env` 或临时文件残留
- 与计划的偏差：无（`V1__init_schema.sql` 仅按计划在 `stl_ledger_entry.biz_type` 注释追加 `MANUAL_CLEARANCE` 并同步重生成 `docs/generated/db-schema.md`，Schema 哈希由 `58514814...` 变为 `cada59d9...`，26 表不变）。
- 遗留技术债：无 `dms-settlement` 遗留缺陷；独立 HTTP/DB 黑盒验收已由 [2026-12-28-dms-settlement-acceptance.md](2026-12-28-dms-settlement-acceptance.md) 完成并判定 Passing（376/376 PASS，初始捕获 D1 修复后经 R1 定向复测关闭）；`dms-integration`（含 `/api/open/**` 验签与受控 CSV 导出）、真实微信/支付宝/银行打款通道 SDK、通用 Outbox Poller 与 CSV 导出端点不在本次范围，仍待后续模块落地。
