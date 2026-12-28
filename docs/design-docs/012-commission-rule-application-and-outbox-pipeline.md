# 012 分润规则应用层、双端只读查询与 Outbox 异步闭环架构设计

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md)、[005-database-schema-design.md](005-database-schema-design.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)、[007-commission-calculation-boundary.md](007-commission-calculation-boundary.md)、[010-order-lifecycle-snapshot-and-reverse-flow.md](010-order-lifecycle-snapshot-and-reverse-flow.md)、[011-settlement-ledger-withdrawal-and-payout-flow.md](011-settlement-ledger-withdrawal-and-payout-flow.md)

## 背景与问题

[007-commission-calculation-boundary.md](007-commission-calculation-boundary.md) 已锁定 `dms-commission` 纯领域分润计算引擎（多级/极差/混合策略、自购起点、深度截断、SKU/类目覆盖与多次部分退款尾差守恒）并完成 98 项纯领域单测；[010-order-lifecycle-snapshot-and-reverse-flow.md](010-order-lifecycle-snapshot-and-reverse-flow.md) 与 [011-settlement-ledger-withdrawal-and-payout-flow.md](011-settlement-ledger-withdrawal-and-payout-flow.md) 已分别完成上游订单事件写入与下游四桶结算账本。

在进入 `dms-commission` 应用层/基础设施层/API 与全链路事件闭环编码前，需明确以下核心架构决策：
1. `cms_rule` 与 `cms_rule_item_override` 的生命周期、默认规则唯一性、配置 JSON 契约、删除保护与 `maxCommissionDepth` 变更兼容性；
2. 高频算佣路径上的 Redis 规则缓存粒度、事务后失效与降级策略；
3. `dms-commission` 消费 `DistributionOrderCreated` / `DistributionOrderSettled` / `ReverseOrderRefunded` 的幂等、乱序自愈、无生效规则降级与 `source_status` 权威判定；
4. 下游 `CommissionCalculated` / `CommissionSettled` / `CommissionReversed` Outbox 事件聚合粒度，以及 `dms-app` 通用 `OutboxEventDispatcher`（轮询、指数退避、死信与多消费者广播）如何一次打通「订单 → 分润 → 结算（及分销商自动晋升）」端到端异步闭环；
5. 模块依赖边界、双端 API 契约（含规则试算）及细分错误码。

## 约束

- **零框架纯领域层不动摇**：`com.ld.dms.commission.domain.*` 继续保持零 Spring / MyBatis-Plus / Jackson / 跨模块依赖；所有持久化、JSON 编解码、缓存与事件编排全部收口在 `application` 与 `infrastructure` 层。
- **不改现有 V1 Schema**：完全复用 `V1__init_schema.sql` 既有的 4 张 `cms_*` 表及 `cmn_outbox_event`、`cmn_event_consume_log`，不新增或修改表结构，不改动已验收的 `dms-tenant-iam` / `dms-order`。
- **单向模块依赖**：`dms-commission` 仅单向依赖 `dms-common` + `dms-tenant-iam`（用于查询 `TenantSettingSnapshot` 与复用 `TenantPermission`），严禁依赖 `dms-order`、`dms-distributor` 或 `dms-settlement`。
- **多租户强隔离与参数化查询**：租户上下文强制由 Token/Outbox 负载恢复，所有查询 100% 参数化，严禁在数据库事务内发起同步外部 HTTP 请求。
- **金额与费率口径**：全链路金额使用 `BIGINT`（单位：分），费率使用 `INT`（单位：万分比 `bps`），与 [006-api-contract-and-auth.md](006-api-contract-and-auth.md) 保持一致。

## 架构全景

```mermaid
flowchart LR
    subgraph Order["dms-order"]
        O1["OrderCreation / Fulfillment / Reverse"]
    end

    subgraph OutboxDB["MySQL (dms-common)"]
        OB[("cmn_outbox_event")]
        IDEMP[("cmn_event_consume_log")]
    end

    subgraph Dispatcher["dms-app OutboxEventDispatcher (ShedLock)"]
        D["每 2s 轮询 NEW(id ASC) -> 路由 -> 指数退避/FAILED"]
    end

    subgraph Commission["dms-commission"]
        RAPI["Rule & Override Service<br/>(写时校验 + afterCommit 淘汰缓存)"]
        CACHE[("Redis<br/>active-rule:{tenantId}")]
        CEH["CommissionEventHandler<br/>(Created / Settled / Refunded)"]
        ENG["Pure Domain Engine (007)<br/>Validator / Calculator / ReversalCalculator"]
        CDB[("cms_rule / cms_rule_item_override<br/>cms_commission_record / cms_commission_reversal")]
    end

    subgraph Downstream["下游消费者 (dms-app 桥接)"]
        STL["dms-settlement<br/>SettlementLedgerService<br/>(bizKey 明细幂等)"]
        DST["dms-distributor<br/>DistributorUpgradeFacade<br/>(自动晋升)"]
    end

    O1 -- "同事务写入" --> OB
    OB --> D
    D -- "DistributionOrderCreated<br/>DistributionOrderSettled<br/>ReverseOrderRefunded" --> CEH
    D -- "DistributionOrderSettled" --> DST
    CEH <--> IDEMP
    CEH --> CACHE
    CACHE -. "miss / 降级" .-> CDB
    CEH --> ENG
    CEH --> CDB
    CEH -- "同事务写入<br/>CommissionCalculated/Settled/Reversed" --> OB
    D -- "Commission*" --> STL
    RAPI --> ENG
    RAPI --> CDB
    RAPI -. "afterCommit delete" .-> CACHE
```

## 决策

### 1. 分润规则生命周期、默认唯一性与配置契约

1. **单默认生效规则与原地版本递增**：
   - 同一租户同一时刻最多允许 **1 条** `status = ACTIVE` 且 `is_default = 1` 的默认规则参与新订单算佣；其余规则可作为草稿或备用方案维护。
   - 启用并设为默认（`activate`）时，在单事务内自动取消同租户原默认规则的默认标记（置 `is_default = 0`），确保任意时刻默认生效规则唯一。
   - 允许原地编辑规则并自动递增 `version`（`version = version + 1`），无需每次修改复制新行——历史订单分润已固化于 `cms_commission_record`，逆向冲正严禁回读规则。
2. **停用与软删除保护**：
   - **允许停用当前默认规则**（`deactivate` 将 `status` 置为 `INACTIVE` 且 `is_default = 0`），用于运营紧急暂停分佣止损；
   - **禁止直接软删除 `ACTIVE` 态规则**（返回 `42218 COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN`，须先停用再删除）；
   - 软删除 `INACTIVE` 规则时，在同事务内级联软删除其名下全部 `cms_rule_item_override`（同步设置 `deleted_at` 与 `delete_token = id`）。
3. **JSON 配置契约与计算模式边界**：
   - `cms_rule`（主规则）**仅允许 `RATE_BPS`（万分比费率）模式**，防止通用规则按件固定金额在低价商品上普遍超实付；
   - `FIXED_AMOUNT`（按件固定金额）**仅允许配置在 `cms_rule_item_override`**（SKU / 类目覆盖）中；
   - `cms_rule_item_override` 当 `participate = false` 时 `override_config_json` 可为 `null`；当 `participate = true` 时需提供强类型配置 JSON：
     ```json
     {
       "strategyType": "HYBRID",
       "calculationMode": "RATE_BPS",
       "levelRates": { "1": 500, "2": 200 },
       "tierDiffRates": { "1": 300, "2": 500 },
       "levelFixedPerUnit": null,
       "tierDiffFixedPerUnit": null
     }
     ```
     其中覆盖规则的 `strategyType` 可选，未填时默认继承所属 `cms_rule` 的 `strategy_type`。
4. **总佣金率封顶上限与 `maxCommissionDepth` 校验边界**：
   - 一期不修改 `tnt_tenant_setting`，总佣金率封顶上限 `maxTotalRateBps` 由 `dms-commission` 应用配置项提供默认值 **`5000` bps（50%）**，平台硬上限严格 `< 10000` bps。
   - **写时强校验**：保存、编辑、启用主规则及保存/编辑覆盖规则时，读取租户当前 `TenantSettingSnapshot.maxCommissionDepth()`，调用 `CommissionRuleValidator` 强校验多级配置深度须在 `1..maxCommissionDepth` 范围内且理论总费率 ≤ `maxTotalRateBps`；校验失败抛出 `42217 COMMISSION_RULE_INVALID`。
   - **算佣期安全截断**：若租户事后调小了 `maxCommissionDepth`，订单算佣时由 `CommissionCalculator` 按租户最新 `maxCommissionDepth` 自动截断有效归因链，不抛异常阻断算佣；自购返佣开关以 `DistributionOrderCreated` 事件中下单瞬间固化的 `selfPurchaseEnabled` 为准。

### 2. Redis 分润规则缓存与失效策略

- **缓存键与结构**：按租户整包缓存当前生效默认规则及其全量 SKU / 类目覆盖映射（Key：`dms:commission:active-rule:{tenantId}`），TTL **10 分钟**。
- **空值防穿透**：当租户无 `ACTIVE` 默认规则时，缓存短 TTL（**60 秒**）的显式空占位标记，避免高频无规则订单反复穿透查库。
- **事务后主动淘汰**：任何修改 `cms_rule` 或 `cms_rule_item_override` 的写事务，均通过 `TransactionSynchronizationManager.registerSynchronization(afterCommit)` 在数据库事务**提交成功后**删除 `dms:commission:active-rule:{tenantId}`，避免事务回滚误删或并发读旧值回填。
- **Redis 降级**：缓存读写发生异常时记录结构化 `WARN` 日志并自动降级直查 MySQL，绝不阻断算佣。

### 3. 上游订单事件消费、无规则处理与乱序防护

`dms-commission` 提供 3 个幂等应用服务处理器，统一由 `dms-app` 的 `OutboxEventDispatcher` 驱动（通过 `TenantContext.runInTenant(tenantId, ...)` 恢复租户上下文）：

| 上游事件 | `consumer_group` | `event_key` | 核心处理逻辑与下游产出 |
| --- | --- | --- | --- |
| `DistributionOrderCreated` | `CMS_ORDER_CREATED` | `ORDER_CREATED:<orderId>` | 1. 订单级锁 + 幂等抢占 `cmn_event_consume_log`；<br>2. 读取租户生效规则快照（缓存优先）；<br>3. 若无生效规则，记录 `WARN` 日志并视为 **0 分润正常消费完成**；<br>4. 逐订单行调用 `CommissionCalculator`，批量落库 `cms_commission_record`（状态 `PENDING`，依赖唯一键 `uk_idempotent_item_ben` 兜底）；<br>5. 若存在 `> 0` 分明细，同事务写入 1 条 `CommissionCalculated` Outbox 事件。 |
| `DistributionOrderSettled` | `CMS_ORDER_SETTLED` | `ORDER_SETTLED:<orderId>` | 1. 订单级锁 + 检查正向消费前置（见下）；<br>2. 幂等抢占 `cmn_event_consume_log`；<br>3. 查询该订单所有 `PENDING` 态 `cms_commission_record`，计算可结算净额 `netAmount = commission_amount - reversed_amount`；将记录更新为 `SETTLED` 并记录 `settled_at`；<br>4. 对 `netAmount > 0` 的记录，同事务聚合写入 1 条 `CommissionSettled` Outbox 事件。 |
| `ReverseOrderRefunded` | `CMS_REVERSE_REFUNDED` | `REVERSE_REFUNDED:<reverseOrderId>` | 1. 订单级锁 + 检查正向消费前置（见下）；<br>2. 幂等抢占 `cmn_event_consume_log`；<br>3. 读取该订单全部历史 `cms_commission_record` 与 `payload.itemAllocations`，调用 `CommissionReversalCalculator`（**严禁回读当前 `cms_rule`**）；<br>4. 逐条以数据库当前 `record.status` 判定 `source_status`（`PENDING -> FROZEN`，`SETTLED -> SETTLED`，已 `FULLY_REVERSED` 跳过），落盘 `cms_commission_reversal`（唯一键 `uk_idempotent_rev`）并累加 `cms_commission_record.reversed_amount`（全退时置 `FULLY_REVERSED`）；<br>5. 若产生 `> 0` 分冲正流水，同事务聚合写入 1 条 `CommissionReversed` Outbox 事件。 |

**乱序与并发防御机制**：
1. **同订单串行化**：`OutboxEventDispatcher` 按 `cmn_outbox_event.id ASC` 顺序拉取；`dms-commission` 在消费三类订单事件时均对 `(tenantId, orderId)` 加 Redisson 分布式锁（`dms:commission:order-lock:{tenantId}:{orderId}`），杜绝同一订单的算佣、结算与冲正并发交错。
2. **区分「乱序」与「0 分润订单」**：消费 `DistributionOrderSettled` 或 `ReverseOrderRefunded` 时，若库中查不到任何 `cms_commission_record`，先查询 `cmn_event_consume_log` 是否已存在 `(tenantId, "CMS_ORDER_CREATED", "ORDER_CREATED:" + orderId)`：
   - **不存在**：说明 `DistributionOrderCreated` 尚未消费完成（乱序），抛出可重试异常（且不写入当前事件的消费日志），交由 `OutboxEventDispatcher` 退避重试；
   - **已存在**：说明该订单本身就是 0 分润（例如未配规则或全不参与分润），正常写入当前事件消费日志并幂等返回。
3. **`source_status` 单一事实源**：逆向冲正严格以 `cms_commission_record.status` 当前真实值映射 `source_status`（`PENDING → FROZEN`，`SETTLED → SETTLED`），不盲信上游事件里的 `orderWasSettled` 快照字段，确保账本扣减桶（冻结桶 vs 可提现/欠款桶）与分润状态 100% 一致。

### 4. 下游 Outbox 契约与 `dms-app` 通用 `OutboxEventDispatcher`

#### 4.1 按单聚合的下游事件契约（`CommissionOutboxEvents`）

`dms-commission` 写入 `cmn_outbox_event` 时，统一采用 `aggregate_type = "COMMISSION"`，按订单/逆向单聚合为 **1 条 Outbox 事件**，避免高明细订单引起 Outbox 行膨胀：

- **`CommissionCalculated`**（`aggregate_id = orderId`）：携带 `tenantId`、`orderId`、`orderNo` 与 `List<CommissionItemPayload>`（`commissionRecordId`、`beneficiaryDistributorId`、`amount`）；
- **`CommissionSettled`**（`aggregate_id = orderId`）：携带 `tenantId`、`orderId`、`orderNo` 与 `List<CommissionItemPayload>`（`commissionRecordId`、`beneficiaryDistributorId`、`netAmount`）；
- **`CommissionReversed`**（`aggregate_id = reverseOrderId`）：携带 `tenantId`、`reverseOrderId`、`reverseNo`、`orderId` 与 `List<ReversalItemPayload>`（`reversalId`、`commissionRecordId`、`beneficiaryDistributorId`、`reversalAmount`、`sourceStatus`）。

#### 4.2 `dms-settlement` 消费桥接（明细级 `bizKey` 幂等）

`dms-app` 桥接 `dms-settlement` 消费者监听上述 3 类事件，遍历明细逐条调用 `SettlementLedgerService`：
- `CommissionCalculated` → `freezeCommission(..., bizKey = "COMM_CALC:" + commissionRecordId, bizNo = orderNo, amount)`
- `CommissionSettled` → `settleCommission(..., bizKey = "COMM_SETTLE:" + commissionRecordId, bizNo = orderNo, netAmount)`
- `CommissionReversed` → 按 `sourceStatus` 路由：
  - `FROZEN` → `reverseFrozenCommission(..., bizKey = "COMM_REV:" + reversalId, bizNo = reverseNo, reversalAmount)`
  - `SETTLED` → `reverseSettledCommission(..., bizKey = "COMM_REV:" + reversalId, bizNo = reverseNo, reversalAmount)`

因 `SettlementLedgerService` 按 `(tenant_id, distributor_id, biz_key)` 强制账本幂等，即便一批明细中途某条因锁争用失败触发整条 Outbox 重试，前序已记账明细自动幂等跳过，绝不重复入账或重复扣款。

#### 4.3 通用 `OutboxEventDispatcher`（`dms-app`）

- **定时拉取**：Spring `@Scheduled`（默认每 2 秒，可通过配置调整/在单测中关闭自动调度并手动触发）+ `@SchedulerLock`（ShedLock 集群单实例保护），按 `id ASC` 每次拉取最多 `100` 条 `status = 'NEW'` 且 `(next_retry_at IS NULL OR next_retry_at <= NOW())` 的记录。
- **多消费者广播**：按 `event_type` 匹配所有注册的 `OutboxEventConsumer` 并依次执行（例如 `DistributionOrderSettled` 同时路由至 `dms-commission` 分润结算与 `dms-distributor` 的 `DistributorUpgradeFacade.onOrderSettled` 自动晋升）；**全部匹配消费者均成功**后才将该行状态更新为 `SENT`。
- **指数退避与死信**：任意消费者抛出异常时，`retry_count + 1` 并按退避序列 `10s -> 30s -> 2m -> 10m -> 30m` 更新 `next_retry_at`（第 1..5 次失败各对应一档退避，仍保持 `NEW`）；当 `retry_count > maxRetries`（默认第 6 次失败）时置为 `FAILED`、`next_retry_at = null` 并输出含 `eventId`/`tenantId`/`eventType` 的结构化 `ERROR` 日志，等待运维排查重放。
- **消费幂等端口复用**：`EventConsumeIdempotencyPort` 增加存在性查询（如 `isConsumed(tenantId, consumerGroup, eventKey)`，供乱序检测使用），底层继续统一落盘 `cmn_event_consume_log`。

### 5. 双端 API 契约与细分错误码

#### 5.1 租户后台 `/api/tenant/v1/commission`

| 方法与路径 | 权限点 | 说明 |
| --- | --- | --- |
| `GET /rules` | `commission:rule:read` | 分页查询分润规则（支持 `status` 筛选） |
| `GET /rules/{ruleId}` | `commission:rule:read` | 查看规则详情（含下属覆盖规则列表） |
| `POST /rules` | `commission:rule:write` | 创建分润规则（默认 `INACTIVE` 或直接启用；写时强校验） |
| `PUT /rules/{ruleId}` | `commission:rule:write` | 原地更新规则并递增 `version`（写时强校验 + 淘汰缓存） |
| `POST /rules/{ruleId}/activate` | `commission:rule:write` | 启用规则（`setDefault=true` 时自动切换唯一默认规则 + 淘汰缓存） |
| `POST /rules/{ruleId}/deactivate` | `commission:rule:write` | 停用规则（默认规则停用后同步清零 `is_default` + 淘汰缓存） |
| `DELETE /rules/{ruleId}` | `commission:rule:write` | 软删除 `INACTIVE` 规则并级联软删除下属覆盖项（`ACTIVE` 态禁止删除） |
| `POST /rules/{ruleId}/simulate` | `commission:rule:read` | 纯内存试算接口（输入商品 SKU/类目、数量、分润基数、是否自购与模拟归因链，返回试算分润明细，不落库） |
| `GET /rules/{ruleId}/overrides` | `commission:rule:read` | 查询指定规则下的 SKU/类目覆盖列表 |
| `POST /rules/{ruleId}/overrides` | `commission:rule:write` | 新增 SKU/类目覆盖（重复目标返回 `40905`） |
| `PUT /rules/{ruleId}/overrides/{overrideId}` | `commission:rule:write` | 更新覆盖规则（写时强校验 + 淘汰缓存） |
| `DELETE /rules/{ruleId}/overrides/{overrideId}` | `commission:rule:write` | 软删除覆盖规则（淘汰缓存） |
| `GET /records` | `commission:record:read` | 分页只读查询分润明细（支持 `orderId`/`beneficiaryDistributorId`/`status`/`commissionType`/时间范围筛选） |
| `GET /records/{recordId}` | `commission:record:read` | 查看单条分润明细及关联冲正流水 |
| `GET /reversals` | `commission:record:read` | 分页只读查询分润冲正流水（支持 `orderId`/`reverseOrderId`/`beneficiaryDistributorId`/时间范围筛选） |

#### 5.2 分销商移动端 `/api/distributor/v1/commission`

全部端点强制锁定当前登录分销商 `beneficiary_distributor_id = currentDistributorId`（越权查他人数据返回 `404` 或仅返回本人集合）：
- `GET /records`：分页只读查询本人分润明细；
- `GET /reversals`：分页只读查询本人分润冲正流水；
- `GET /summary`：汇总本人待结算分润总额、已结算净分润总额与累计已冲正总额。

#### 5.3 新增业务错误码（同步 `dms-common` `ErrorCode`）

| HTTP 状态码 | 错误码 | 枚举名 | 语义 |
| --- | --- | --- | --- |
| `409` | `40905` | `COMMISSION_OVERRIDE_EXISTS` | 同一分润规则下已存在相同维度与目标的覆盖配置 |
| `422` | `42217` | `COMMISSION_RULE_INVALID` | 分润规则或覆盖配置校验未通过（费率越界、深度超租户上限或理论总佣金率超封顶） |
| `422` | `42218` | `COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN` | 启用态分润规则禁止直接删除，请先停用 |

## 备选方案

- **每次编辑规则生成新版本行**：需要额外维护历史版本与覆盖项复制，而分润结果已固化在 `cms_commission_record` 且冲正不回读规则，复制新行收益极低且增加运营心智，故放弃。
- **租户无生效规则时抛异常进入 Outbox 重试/死信**：会导致新开通未配规则或主动停用分佣的租户堆积大量死信事件并阻塞全局队列，故放弃。
- **按单条 `cms_commission_record` 拆分写多条 Outbox 事件**：一笔多行多级订单会产生 5–15 条 Outbox 行，放大表扫描与轮询延迟；改为按单聚合 + 账本明细级 `bizKey` 幂等更简洁高效。
- **通过改 `tnt_tenant_setting` 表增加 `max_total_rate_bps` 列**：属于低频平台风控阈值，改表会波及已验收的 `dms-tenant-iam` 与全套测试，一期用应用配置默认值 `5000` bps 性价比最高。

## 影响

- **正向影响**：
  - `dms-commission` 应用层与基础设施层边界完全清晰，纯领域引擎（007）零改动直接复用；
  - `dms-app` 补齐 `OutboxEventDispatcher` 后，「开放回调 → `dms-order` → `dms-commission` → `dms-settlement` / `dms-distributor`」全链路核心业务流彻底打通。
- **代价与注意事项**：
  - `dms-commission/pom.xml` 需新增对 `dms-tenant-iam`（及缓存/序列化所需依赖）的单向依赖，并配置 ArchUnit 或包边界测试确保 `domain` 包继续零框架零跨模块依赖；
  - `EventConsumeIdempotencyPort` 扩展 `isConsumed` 后需同步补齐既有 `MyBatisEventConsumeIdempotencyAdapter` 与相关测试桩。

## 验证方式

1. **单元与组件测试（`dms-commission` + `dms-app`）**：
   - 规则 CRUD、唯一默认切换、停用/删除保护、级联软删除覆盖、`maxCommissionDepth` 写时校验与算佣期截断、规则试算；
   - 规则缓存命中、空值防穿透、`afterCommit` 淘汰与 Redis 降级直查 DB；
   - 三类事件处理器幂等性、无生效规则 0 分润消费、`Settled`/`Refunded` 早于 `Created` 到达时的乱序重试 vs 0 分润跳过、`source_status` 权威判定；
   - `OutboxEventDispatcher` 顺序拉取、多消费者广播、指数退避（五档 `10s/30s/120s/600s/1800s`）与超过 `maxRetries` 次重试后转 `FAILED`。
2. **真实 MySQL + Redis 端到端集成测试（`make verify-integration`）**：
   - 开放回调落单 → Outbox 自动算佣 → 结算账户冻结入账 → 售后期结算 → 分润转已结算 + 结算账户冻结转可提现 + 分销商自动晋升 → 逆向退款 → 精准/分摊冲正 → 冻结扣减或转待抵扣欠款，全链路四桶守恒与多租户隔离验证。
3. **统一验证门禁**：执行 `make verify-backend`、`make verify-integration` 与独立 HTTP/DB 验收，结果登记至 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。
