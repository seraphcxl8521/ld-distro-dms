# dms-commission 应用层、双端 API 与全仓 Outbox 异步闭环实现计划

- 状态：Completed
- 负责人：主控编排 Agent（Orca 多智能体并行协同：`antigravity` / `claude` / `pi`）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[007-commission-calculation-boundary.md](../../design-docs/007-commission-calculation-boundary.md)、[012-commission-rule-application-and-outbox-pipeline.md](../../design-docs/012-commission-rule-application-and-outbox-pipeline.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[010-order-lifecycle-snapshot-and-reverse-flow.md](../../design-docs/010-order-lifecycle-snapshot-and-reverse-flow.md)、[011-settlement-ledger-withdrawal-and-payout-flow.md](../../design-docs/011-settlement-ledger-withdrawal-and-payout-flow.md)

## 目标

基于已完成的 `dms-commission` 纯领域分润计算引擎（[007](../../design-docs/007-commission-calculation-boundary.md)）与架构设计方案（[012](../../design-docs/012-commission-rule-application-and-outbox-pipeline.md)），交付：
1. `dms-commission` 持久层、规则/覆盖管理服务、纯内存试算、Redis 规则整包缓存及双端只读查询；
2. `dms-commission` 幂等订单事件消费处理器（`DistributionOrderCreated` / `DistributionOrderSettled` / `ReverseOrderRefunded`）与按单聚合下游事件（`CommissionCalculated` / `CommissionSettled` / `CommissionReversed`）；
3. `dms-app` 通用 `OutboxEventDispatcher`（ShedLock 定时拉取、多消费者广播、5 次指数退避与死信标记）及 `dms-settlement` / `dms-distributor` 事件消费桥接，打通「订单 → 分润 → 结算 & 自动晋升」端到端异步闭环；
4. 租户端与分销商端 HTTP API、完整单测与真实 MySQL + Redis 端到端集成测试，通过 `make verify-backend` 与 `make verify-integration`。

## 背景与约束

- `com.ld.dms.commission.domain.*` 严格保持零框架、零跨模块依赖；
- 不修改现有 `V1__init_schema.sql` 表结构，复用 4 张 `cms_*` 表及 `cmn_outbox_event`、`cmn_event_consume_log`；
- `dms-commission` 仅单向依赖 `dms-common` + `dms-tenant-iam`；
- 所有查询 100% 参数化，金额单位为 `BIGINT` 分，费率单位为 `INT` 万分比（`bps`）。

## 范围与非目标

- **范围**：
  - `dms-common` 错误码（`40905`/`42217`/`42218`）与 `EventConsumeIdempotencyPort.isConsumed(...)`；
  - `dms-distributor` 幂等适配器方法补齐；
  - `dms-commission` 应用层、基础设施层、缓存与双端只读/试算能力；
  - `dms-app` 通用 `OutboxEventDispatcher`、全链路消费者桥接、双端 Controller 及 E2E 集成测试；
  - 权威文档与质量基线同步。
- **非目标**：
  - 不新增/变更 V1 数据库表结构，不在 `tnt_tenant_setting` 新增 `max_total_rate_bps` 列；
  - 不实现死信事件 Web 管理 UI；
  - 不涉及前端页面开发。

## 并行编排拓扑与委派策略

### 并行波次 DAG

```text
Wave 0 (底座串行):  T01 (公共契约/依赖) ──▶ T02 (Entity/Mapper/Codec)
                                                   │
                 ┌──────────────────┬──────────────┼──────────────┬──────────────────┐
                 ▼                  ▼              ▼              ▼                  ▼
Wave 1 (并行):  T03a (规则CRUD)   T04a (Created)  T04b (Settled) T04c (Refunded)   T05 (只读查询)
                 │                                                                   │
                 ▼                                                                   │
                T03b (Redis缓存)      T06a (Outbox调度器) ──▶ T06b (事件桥接装配)     │
                 └──────────────────────────┬────────────────────────────────────────┘
                                            ▼
Wave 2 (并行):                  T07 (租户端 API)  ‖  T08 (分销商端 API)
                                            │
                                            ▼
Wave 3 (收口):                 T09 (MySQL/Redis E2E 集成测试) ──▶ T10 (全量门禁与文档同步)
```

### 难度打分、再拆细与智能体路由

- **路由规则**：难度 **4** → `antigravity`｜难度 **3** → `claude`｜难度 **2 / 1** → `pi`。
- **拆细原则**：预估时长尽量控制在 5 分钟左右；初评 > 10 分钟或难度 4 分的大任务已预先拆细为多个 4–6 分钟子任务（原订单三类事件处理器 15m/4分 → `T04a`/`T04b`/`T04c`；规则与缓存 11m/3分 → `T03a`/`T03b`；Outbox 调度与桥接 11m/3分 → `T06a`/`T06b`）。
- **并发与监控规则**：
  - 每波最多并行启动 **4 个** Orca worker，采用 `--worktree new-child` 独立工作树隔离；完成后合入主分支并做增量编译测试；
  - 每 **3 分钟**巡检一次在跑子任务进度；
  - 单任务运行约 **30 分钟**未完成时触发停止并再拆细：**停止前先要求该 worker 记录已完成文件、已通过测试与未完成清单**，再基于剩余工作拆细重派，避免重复执行。

## 步骤

### Wave 0：公共契约与持久层底座

- [x] **T01**（`pi`｜难度 1｜预估 4m｜依赖：无）：`dms-common` 新增 `ErrorCode`（`40905 COMMISSION_OVERRIDE_EXISTS`、`42217 COMMISSION_RULE_INVALID`、`42218 COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN`）；`EventConsumeIdempotencyPort` 增加 `isConsumed(long tenantId, String consumerGroup, String eventKey)` 并补齐 `MyBatisEventConsumeIdempotencyAdapter` 与其单测；更新 `dms-commission/pom.xml` 单向依赖 `dms-tenant-iam` / Redis / Redisson / Jackson。
- [x] **T02**（`pi`｜难度 2｜预估 5m｜依赖：T01）：`dms-commission` 实现 4 张 `cms_*` 表的 Entity/Mapper、`RuleConfigCodec`（强类型 JSON 编解码）、`CommissionProperties`（默认 `maxTotalRateBps=5000`），并编写映射与编解码单测（验证 `domain` 包零框架依赖）。

### Wave 1：核心业务与 Outbox 引擎（最多 4 路并行）

- [x] **T03a**（`pi`｜难度 2｜预估 6m｜依赖：T02）：实现 `CommissionRuleCommandService`（规则/覆盖 CRUD、唯一默认切换、原地递增 `version`、停用/删除保护、级联软删覆盖、写时 `maxCommissionDepth` 强校验）及 `CommissionSimulateService`（纯内存试算）+ 单测。
- [x] **T03b**（`pi`｜难度 2｜预估 5m｜依赖：T03a）：实现 `ActiveRuleCacheService`（`dms:commission:active-rule:{tenantId}` 整包缓存 10m、无规则 60s 空占位、`afterCommit` 主动淘汰、Redis 异常降级直查 DB）并接入规则服务 + 单测。
- [x] **T04a**（`claude`｜难度 3｜预估 5m｜依赖：T02）：定义 `CommissionOutboxEvents` 契约；实现 `OrderCreatedCommissionHandler`（订单锁、幂等抢占、无规则 0 分润降级、调用 `CommissionCalculator`、落库 `cms_commission_record` + 写聚合 `CommissionCalculated`）+ 单测。
- [x] **T04b**（`claude`｜难度 3｜预估 5m｜依赖：T02）：实现 `OrderSettledCommissionHandler`（订单锁、查 `isConsumed` 区分乱序重试 vs 0 分润跳过、计算净额 `commission - reversed`、置 `SETTLED` + 写聚合 `CommissionSettled`）+ 单测。
- [x] **T04c**（`claude`｜难度 3｜预估 6m｜依赖：T02）：实现 `ReverseOrderCommissionHandler`（订单锁、乱序检测、调用 `CommissionReversalCalculator` 严禁回读规则、以 `record.status` 判定 `source_status`、落 `cms_commission_reversal` + 更新 `reversed_amount` + 写聚合 `CommissionReversed`）+ 单测。
- [x] **T05**（`pi`｜难度 2｜预估 5m｜依赖：T02）：实现 `CommissionQueryService`（租户/分销商分页查明细与冲正流水、分销商汇总统计、排序白名单与 `pageSize<=100`）并实现 `CommissionQueryFacade` + 单测。
- [x] **T06a**（`claude`｜难度 3｜预估 6m｜依赖：T01）：在 `dms-app` 定义 `OutboxEventConsumer` 接口，扩展 `OutboxEventMapper`，实现 `OutboxEventDispatcher`（ShedLock 每 2s 拉取 100 条 `id ASC`、多消费者广播、全成功置 `SENT`、5 次指数退避 `10s/30s/2m/10m/30m` 转 `FAILED`）+ 单测。
- [x] **T06b**（`claude`｜难度 3｜预估 5m｜依赖：T04a, T04b, T04c, T06a）：在 `dms-app` 装配 `Order*` → `dms-commission` / `DistributorUpgradeFacade`，以及 `Commission*` → `SettlementLedgerService`（`COMM_CALC:`/`COMM_SETTLE:`/`COMM_REV:` 明细级 `bizKey` 幂等）+ 单测。

### Wave 2：双端 HTTP Controller（2 路并行）

- [x] **T07**（`pi`｜难度 2｜预估 6m｜依赖：T03b, T05）：实现 `TenantCommissionController`（`/api/tenant/v1/commission/**` 15 个端点、RBAC 权限点绑定、请求校验 DTO）+ MockMvc 测试。
- [x] **T08**（`pi`｜难度 1｜预估 4m｜依赖：T05）：实现 `DistributorCommissionController`（`/api/distributor/v1/commission/records|reversals|summary`，强绑定登录 `distributorId`）+ MockMvc 测试。

### Wave 3：端到端集成测试、全量门禁与文档收口

- [x] **T09**（`claude`｜难度 3｜预估 8m｜依赖：T06b, T07, T08）：编写 `CommissionOutboxMysqlRedisIntegrationTest`（真实 MySQL + Redis 端到端闭环：开放回调落单 → Outbox 算佣 → 冻结入账 → 结算解冻与自动晋升 → 逆向冲正/欠款 → 乱序自愈 → 规则缓存淘汰 → 多租户隔离）。
- [x] **T10**（`pi`｜难度 1｜预估 5m｜依赖：T09）：运行 `make verify-backend` 与 `make verify-integration`；同步更新 `006-api-contract-and-auth.md`、`ARCHITECTURE.md`、`AGENTS.md`、`docs/QUALITY_SCORE.md`、`docs/PLANS.md`，并将本计划归档至 `docs/exec-plans/completed/`。

## 验证

- 命令或检查：
  - `make verify-backend`
  - `make verify-integration`
  - `make generate-db-schema`（确认 Schema 无漂移）
- 预期结果：
  - 全量后端单测与真实 MySQL/Redis 集成测试 100% 通过；
  - `dms-commission` 纯领域包零框架依赖；
  - 全链路四桶账本守恒、多租户隔离与乱序自愈验证通过。

## 风险与回退

- **并行合并冲突风险**：通过 Wave 0 锁定公共契约 + Wave 1/2 独立 worktree 按包边界隔离降低冲突；每波合入后立即跑 `mvn test-compile` 验证。
- **单任务超长卡死风险**：3 分钟定时巡检 + 30 分钟熔断交接机制（停止前必须落盘已完成清单），按剩余工作再拆细重派。
- **Outbox 调度器干扰既有集成测试**：`OutboxEventDispatcher` 定时开关可通过配置项控制，集成测试按需显式触发或启用，避免与其他测试用例的 Outbox 数据互相干扰。

## 结果（完成时填写）

- 实际结果：已完成 `dms-commission` 应用层、规则/覆盖管理与 Redis 规则缓存、纯内存试算、订单事件消费与逆向冲正、双端只读/试算 API，以及 `dms-app` 通用 `OutboxEventDispatcher` 与全链路事件消费者桥接；权威文档已同步并归档本计划。
- 验证证据：
  - `make generate-db-schema`：26 tables（`sha256=2fd2c852098c3d3095d32a18e6e992bb2b8c1138d12e0bd9ea6391803221d404`），`git diff docs/generated/db-schema.md` 无漂移；
  - `make verify-backend`：1090/1090 PASS（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 110 + `dms-order` 110 + `dms-commission` 189 + `dms-settlement` 107 + `dms-integration` 73 + `dms-app` 317），0 failures/errors/skipped；
  - `make verify-integration`（本地 `.env` + 真实 MySQL 8.0.46 + Redis 7）：34/34 PASS（Order 5 + Iam 2 + Distributor 7 + MysqlRuntime 3 + SettlementPayout 4 + CommissionOutbox 4 + SettlementLedger 4 + Integration 5），0 failures/errors/skipped。
- 与计划的偏差：无功能范围偏差；T10 额外同步了 `docs/PLANS.md` 的已归档计划列表。
- 遗留技术债：无新增；`dms-commission` 独立 HTTP 黑盒验收、受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E 仍为 `Not measured`。
