# 010 正逆向分销订单生命周期、归因快照固化、逆向分摊与定时结算设计

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[core-business-flows.md](../product-specs/core-business-flows.md)、[001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)、[003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md)、[005-database-schema-design.md](005-database-schema-design.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)、[007-commission-calculation-boundary.md](007-commission-calculation-boundary.md)、[009-distributor-hierarchy-auth-and-upgrade.md](009-distributor-hierarchy-auth-and-upgrade.md)

## 背景与问题

`dms-order` 作为核心域模块，承载正向分销订单落单与归因快照固化、履约节点推进、`T+N` 售后期结算与结算挂起（Settlement Hold）以及逆向订单三态流转。在进入编码前，需一次性锁定以下关键领域边界与工程取舍：

1. **金额守恒与 0 元/全退订单语义**：正向落单时整单实付、运费与订单行实付/分润基数的校验关系，以及未结算全额退款（`CLOSED`）与已结算全额退款（保持 `SETTLED`）的状态边界。
2. **外部履约回调乱序与跳级**：上游商城/ERP 可能跳过 `SHIPPED` 直接推送 `RECEIVED`，或对虚拟商品直接推送“订单完结”，也可能乱序到达过期状态。
3. **无行明细整单退款的跨模块分摊一致**：当一笔订单混合发生无行明细整单退款与带行明细部分退款时，若 `dms-order` 与 `dms-commission` 分摊口径不一致，会导致订单行剩余可退额度失准或冲正账单漂移。
4. **逆向并发校验、结算挂起解除与晋升业绩口径**：多笔 `PROCESSING` 逆向单并发时的可退校验策略、解除挂起后已过 `T+N` 的立即结算语义，以及部分退款后订单结算给分销商晋升的净业绩口径。
5. **模块单向依赖与 Outbox 事件自包含**：`dms-order` 如何在不依赖 `dms-commission`、不直接同步耦合 `dms-distributor` 晋升逻辑的前提下，完整驱动下游算佣、结算、冲正与晋升。

## 约束

- 严格遵守 [001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md) 的单向依赖与禁止跨模块访问表红线：`dms-order` 仅单向依赖 `dms-common`、`dms-tenant-iam`（`TenantQueryFacade`）与 `dms-distributor`（`AttributionSnapshotFacade`），**严禁依赖 `dms-commission`、`dms-settlement` 或 `dms-integration`**。
- 严格遵守 [002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md) 与 [008-iam-auth-rbac-and-tenant-context.md](008-iam-auth-rbac-and-tenant-context.md) 的 Fail-Closed `TenantContext` 规则；跨租户定时任务处理每笔订单前必须显式绑定并在 `finally` 清理 `TenantContext`。
- 金额统一使用 `BIGINT`（单位：分）与 `Money` 值对象，严禁浮点运算；现有 4 张 `ord_*` 表（`ord_distribution_order`、`ord_order_item`、`ord_attribution_snapshot`、`ord_reverse_order`）保持**零 DDL 变更**。

## 决策

### 1. 正向落单校验、幂等防篡改与归因快照固化

- **金额与行明细校验**：
  - 订单必须至少包含 1 条订单行，每条订单行须满足 `quantity > 0`、`paid_amount >= 0`、`freight_amount >= 0`；
  - 强制守恒：`sum(item.paid_amount) + freight_amount == total_paid_amount`；
  - 订单行 `commissionable_amount` 未显式传入时默认等于 `item.paid_amount`；显式传入时须满足 `0 <= item.commissionable_amount <= item.paid_amount`（兼容赠品、积分抵扣等不可计佣部分）；
  - 整单 `commissionable_amount = sum(item.commissionable_amount)`，**强制要求 `commissionable_amount > 0`**（纯 0 元可分润订单直接返回 `422`，避免垃圾单污染订单表与晋升有效订单数）。
- **幂等重放与防篡改**：
  - 按唯一键 `(tenant_id, channel_code, external_order_no)` 做幂等落单；
  - 若该外部单号已存在，校验核心指纹（`distributor_id`、`total_paid_amount`、`commissionable_amount`、订单行数）：完全一致时幂等返回既有 `orderId` 与 `orderNo`（不重复写 Outbox 事件）；指纹不一致时抛出 `409 CONFLICT`（`ORDER_IDEMPOTENCY_CONFLICT`）防止静默覆盖。
- **自购标识与归因快照固化**：
  - `ord_distribution_order.is_self_purchase` 一期以**上游下单回调显式透传的 `isSelfPurchase`（默认 `false`）为准**；
  - 下单时同步调用 `TenantQueryFacade.getTenantSetting(tenantId)` 读取 `self_purchase_commission` 并固化至 `ord_attribution_snapshot.self_purchase_enabled`；
  - 同步调用 `AttributionSnapshotFacade.snapshotChain(tenantId, directDistributorId)` 获取完整祖先链（若直推分销商不存在抛 `404 NOT_FOUND`，非 `ACTIVE` 抛 `40305 DISTRIBUTOR_NOT_ACTIVE` 拒绝落单），将完整 `List<AttributionNode>`（含 `distributorId`、`level`、`tierId`、`tierLevel`、`status`）原样固化至 `ord_attribution_snapshot.chain_json`；
  - `ord_attribution_snapshot.rule_version` 在 `dms-order` 落单时留 `NULL`，保持 `dms-order` 零依赖 `dms-commission`（分润侧消费事件时自行记录生效规则版本）。
- **编号生成**：`order_no` 与 `reverse_no` 由系统生成（如 `ORD` / `REV` 前缀 + 雪花 ID），租户内唯一且不可修改。

### 2. 正向履约状态机（单调递增、跳级与完结）

```mermaid
stateDiagram-v2
    [*] --> PAID: 正向支付落单
    PAID --> SHIPPED: 发货回调
    PAID --> RECEIVED: 跳级签收回调
    SHIPPED --> RECEIVED: 确认收货回调
    PAID --> SETTLED: 上游直推完结(无PROCESSING逆向单)
    SHIPPED --> SETTLED: 上游直推完结(无PROCESSING逆向单)
    RECEIVED --> SETTLED: 到期T+N或直推完结(无PROCESSING逆向单)
    PAID --> CLOSED: 未结算前全额退完
    SHIPPED --> CLOSED: 未结算前全额退完
    RECEIVED --> CLOSED: 未结算前全额退完
    SETTLED --> SETTLED: 结算后售后全退(保持SETTLED)
```

- **单调递增 + 允许正向跳级 + 幂等忽略过期状态**：
  - 状态序为 `PAID < SHIPPED < RECEIVED < SETTLED`（`CLOSED` 为未结算全退终态）；
  - 允许正向跳级（如 `PAID -> RECEIVED`）；
  - 收到过期旧状态（例如已 `RECEIVED`/`SETTLED` 再收到 `SHIPPED`，或已 `SETTLED` 再收到 `RECEIVED` / 完结通知）时，按幂等成功忽略返回，不报错也不回退状态；
  - 对已 `CLOSED` 订单收到履约推进通知时按幂等忽略或拒绝状态回退（不重新激活为 `RECEIVED`/`SETTLED`）。
- **确认收货与 `T+N` 固化**：
  - 首次进入 `RECEIVED` 时记录 `received_at`，并按当时 `TenantQueryFacade.settlementWindowDays(tenantId)` 固化计算 `expected_settle_at = received_at + N days`；
  - 后续租户修改 `settlement_window_days` **不回溯重算**已签收在途订单的 `expected_settle_at`。
- **兼容上游直接推送“订单完结”**：
  - 对 `PAID`/`SHIPPED`/`RECEIVED` 订单收到上游“订单完结（`COMPLETED`）”通知时，先加订单行锁：
    - 若无 `PROCESSING` 逆向单，直接推进至 `SETTLED`（`received_at` 为空时补填为 `settled_at`，跳过 `T+N` 等待）并写入 `DistributionOrderSettled` Outbox 事件；
    - 若存在 `PROCESSING` 逆向单，将 `expected_settle_at` 设为当前时间、置 `settlement_hold = 1`，待全部逆向单终结后立即触发结算。
- **`CLOSED` 终态语义**：
  - 仅在订单**尚未结算**（`PAID`/`SHIPPED`/`RECEIVED`）且累计退款额 `refunded_amount == commissionable_amount`（全部可分润金额已退完）且无其他 `PROCESSING` 逆向单时，自动将 `order_status` 置为 `CLOSED`、`settlement_hold = 0`，不再进入 `SETTLED` 也不触发分销商晋升；
  - 订单处于 **`SETTLED`** 后再发生部分或全额退款，主状态保持 `SETTLED`（由 `refunded_amount` 与逆向单记录体现已退金额），不破坏历史结算事实。

### 3. 逆向订单三态流转、并发校验与行级分摊对齐

- **三态与一步直达**：
  - 逆向订单支持 `PROCESSING`（售后申请中）、`REFUNDED`（退款成功）、`CLOSED`（售后关闭/撤销）；
  - **允许上游跳过 `PROCESSING` 直接推送 `REFUNDED`**，由 `dms-order` 在单事务内一步创建并完成退款扣减与事件写入；
  - 幂等唯一键为 `(tenant_id, external_reverse_no)`：同一外部逆向单重复推送相同终态（`REFUNDED` / `CLOSED`）或重复 `PROCESSING` 时幂等返回；禁止已达终态（`REFUNDED` / `CLOSED`）的逆向单逆向回退至 `PROCESSING` 或切换至另一终态（返回 `422`）。
- **跨订单外部逆向单号归属守卫**：
  - 全部逆向流转入口（`applyReverseOrder`、`refundReverseOrder`、`closeReverseOrder`）在按外部逆向单号命中已有逆向单后，均校验 `reverse.orderId == order.id`；若该外部逆向单号实际归属其他订单，抛出 `42207 ORDER_STATE_INVALID`（不产生任何 DB 写入），避免跨订单误退或误关。
- **订单行锁串行化与并发可退校验**：
  - 同一 `order_id` 的所有逆向单创建/状态变更、履约推进与结算操作，统一通过 `SELECT ... FOR UPDATE` 锁定 `ord_distribution_order` 行串行执行；
  - **`PROCESSING` 阶段**：校验 `0 < refund_amount <= (order.commissionable_amount - order.refunded_amount)`（带行明细时同时校验各行退款额 `<= 行剩余可退额`、退款数量 `<= 行剩余可退数量`）；不按多笔 `PROCESSING` 之和预占，避免上游未及时关闭旧售后单阻塞新申请。若正向单尚未结算，立即置 `order.settlement_hold = 1`。
  - **`REFUNDED` 阶段（终态强校验）**：严格校验本笔 `refund_amount <= (order.commissionable_amount - order.refunded_amount)`（带行明细则逐行校验 `refundAmount <= item.commissionable_amount - item.refunded_amount` 且 `refundQuantity <= item.quantity - item.refunded_quantity`），任何超额直接返回 `422`（`REVERSE_AMOUNT_EXCEEDED` / `REVERSE_QUANTITY_EXCEEDED`）。
- **无行明细整单退款的确定性分摊（与 `007` 完全一致）**：
  - 当 `has_item_detail == 0` 且逆向单置为 `REFUNDED` 时，由 `dms-order` 在当前订单行锁事务内，按与 [007-commission-calculation-boundary.md](007-commission-calculation-boundary.md) 第 4.4 节完全一致的确定性算法分摊至仍有剩余可退额（`rem_i = item.commissionable_amount - item.refunded_amount > 0`）的订单行：
    1. 记 `S = sum(rem_i)`，各行先算 `alloc_i = (T * rem_i) / S`（`BigInteger` 中间运算防溢出，向下取整）；
    2. 尾差 `delta = T - sum(alloc_i)` 按 **`rem_i` 降序、相等时 `order_item_id` 升序** 依次补入各行：每行补入 `extra_i = min(delta, rem_i - alloc_i)`，同步更新 `alloc_i += extra_i`、`delta -= extra_i`，直至 `delta == 0`，确保 `sum(alloc_i) == T` 严格守恒（与 `007` 第 4.4 节及 `CommissionReversalCalculator` 的 `min(delta, space)` 尾差算法一致）；
  - `dms-order` 同步累加更新各受影响行的 `ord_order_item.refunded_amount`（`refunded_quantity` 仅在带行明细且有退货数量时累加）与 `ord_distribution_order.refunded_amount`；
  - 将最终逐行分摊结果（含 `orderItemId`、`refundAmount`、`refundQuantity`、`cumRefundedAmount`、`itemCommissionableAmount`）固化写入 `ord_reverse_order.items_json` 与 `ReverseOrderRefunded` Outbox 事件负载，确保订单侧剩余可退额与分润侧冲正 100% 一致。

### 4. 结算挂起解除与 ShedLock 定时结算任务

- **解除结算挂起与立即结算**：
  - 每当某笔逆向单从 `PROCESSING` 变为 `CLOSED` 或 `REFUNDED` 时，在同一订单行锁事务内复查该订单是否还存在其他 `PROCESSING` 逆向单：
    - 若仍有其他 `PROCESSING` 逆向单：保持 `settlement_hold = 1`；
    - 若已无任何 `PROCESSING` 逆向单：将 `settlement_hold` 置回 `0`；
      - 若正向单尚未结算且 `refunded_amount == commissionable_amount`，直接置为 `CLOSED`；
      - 否则若正向单状态为 `RECEIVED` 且 `expected_settle_at <= now`，**在同一事务内立即推进至 `SETTLED`** 并写入 `DistributionOrderSettled` Outbox 事件；
      - 否则等待 `expected_settle_at` 到期由定时任务结算。
- **ShedLock 定时结算扫描**：
  - 定时任务 `OrderSettlementScheduler` 位于 `dms-app`（满足 `@Scheduled` 集中声明架构守卫），通过 `@Scheduled(fixedDelayString = ..., initialDelayString = ...)` 周期触发，并标注 `@SchedulerLock(name = "dms:order:settle-scan", ...)` 防止多节点重复扫描；`scanAndSettleDueOrders()` 返回 `Integer`（已结算订单数，避免 ShedLock 对原始返回类型抛 `LockingNotSupportedException`）；
  - 按索引 `idx_settle_scan(order_status, settlement_hold, expected_settle_at)` 跨租户分批查询到期候选订单 ID 与 `tenant_id`（每批上限 `200` 条，单轮最多 `20` 批，防止长事务与单轮无限扫描）；
  - 每笔订单在**独立事务（`REQUIRES_NEW`）**内处理：先以该订单 `tenant_id` 显式绑定 `TenantContext`（`finally` 中 `clear()`），再通过 `SELECT ... FOR UPDATE` 锁定订单行并二次复核 `order_status == RECEIVED && settlement_hold == 0 && expected_settle_at <= now`（以及不存在 `PROCESSING` 逆向单），通过后推进至 `SETTLED` 并写入 `DistributionOrderSettled` Outbox 事件。单笔失败仅记告警日志，不阻塞同批次其他订单。

### 5. 自包含 Outbox 领域事件契约

`dms-order` 统一在业务本地事务内通过 `OutboxEventPublisher` 向 `cmn_outbox_event` 写入事件（`aggregate_type = "ORDER"`，`aggregate_id = order.id`），**不直接同步调用 `dms-commission` 或 `DistributorUpgradeFacade`**。所有事件负载均为自包含 JSON，下游消费者无需反查 `dms-order`：

| 事件类型（`event_type`） | 触发时机 | 关键负载字段（`payload_json`） | 主要消费者 |
| --- | --- | --- | --- |
| `DistributionOrderCreated` | 正向支付落单成功 | `tenantId`, `orderId`, `orderNo`, `externalOrderNo`, `channelCode`, `directDistributorId`, `isSelfPurchase`, `selfPurchaseEnabled`, `totalPaidAmount`, `freightAmount`, `commissionableAmount`, `items[{orderItemId, externalItemId, externalSkuId, externalCategoryId, skuName, quantity, paidAmount, commissionableAmount}]`, `attributionChain[{distributorId, level, tierId, tierLevel, status}]`, `createdAt` | `dms-commission`（计算待结算分润） |
| `DistributionOrderSettled` | 正向订单推进至 `SETTLED` | `tenantId`, `orderId`, `orderNo`, `directDistributorId`, `commissionableAmount`, `refundedAmount`, `netSettledAmount`（`= commissionableAmount - refundedAmount`）, `settledAt` | `dms-commission`（分润置为已结算）、`dms-distributor`（按 `netSettledAmount` 累加结算业绩并评估自动晋升） |
| `ReverseOrderRefunded` | 逆向单推进至 `REFUNDED` | `tenantId`, `reverseOrderId`, `reverseNo`, `externalReverseNo`, `orderId`, `orderNo`, `reverseType`, `refundAmount`, `hasItemDetail`, `orderWasSettled`, `itemAllocations[{orderItemId, refundAmount, refundQuantity, cumRefundedAmount, itemCommissionableAmount}]`, `refundedAt` | `dms-commission`（按行精准冲正） |

> **晋升业绩防刷口径**：`DistributionOrderSettled` 显式携带 `netSettledAmount = commissionableAmount - refundedAmount`；上游未结算全退单已转 `CLOSED` 不会发此事件，部分退单仅按净结算金额计入分销商晋升业绩。

### 6. 一期模块接口、HTTP API 边界与细分错误码

- **写侧 Java 命令门面（`OrderCommandFacade`）**：
  - 供后续 `dms-integration`（`/api/open/v1/**` 验签防腐后）与集成测试调用，不在 `/api/tenant/**` 暴露手工造单或手工修改订单状态接口（保持外部商城为唯一交易事实源）：
    - `createPaidOrder(CreatePaidOrderCommand)` → `OrderCommandResult`
    - `markShipped(MarkOrderShippedCommand)` → `OrderCommandResult`
    - `markReceived(MarkOrderReceivedCommand)` → `OrderCommandResult`
    - `markCompleted(MarkOrderCompletedCommand)` → `OrderCommandResult`
    - `applyReverseOrder(ApplyReverseOrderCommand)` → `ReverseOrderCommandResult`
    - `refundReverseOrder(RefundReverseOrderCommand)` → `ReverseOrderCommandResult`（支持跳过 `PROCESSING` 一步创建并退款）
    - `closeReverseOrder(CloseReverseOrderCommand)` → `ReverseOrderCommandResult`
- **读侧 HTTP API**：
  - 分页统一采用 MyBatis-Plus `Page<T>` 参数化分页（`PaginationInnerInterceptor` 注册在 `TenantLineInnerInterceptor` 之后，`pageSize <= 100` 经 `PageQuery` 校验），不使用 `.last(...)` 字符串拼接 LIMIT；
  - 全部订单读接口仅暴露 `GET`，对只读端点发起 `POST/PUT/DELETE` 等写方法由 `GlobalExceptionHandler` 捕获 `HttpRequestMethodNotSupportedException` 返回 HTTP `405` 与错误码 `40500`（不得返回 `500`）；
  - **租户管理端（`/api/tenant/v1/orders/**`，均需 `TenantPermission.ORDER_READ`）**：
    - `GET /api/tenant/v1/orders`：正向分销订单分页查询（支持 `orderNo`、`externalOrderNo`、`distributorId`、`orderStatus`、`settlementHold`、时间范围 `[from, to)`、`pageSize <= 100`）；
    - `GET /api/tenant/v1/orders/{orderId}`：订单详情（含订单行列表 `items`、归因快照 `attributionSnapshot`、关联逆向单列表 `reverseOrders`）；
    - `GET /api/tenant/v1/reverse-orders`：逆向订单分页查询（支持 `reverseNo`、`externalReverseNo`、`orderId`、`status`、`reverseType`、时间范围 `[from, to)`）。
  - **分销商移动端（`/api/distributor/v1/orders/**`，需有效 `distributor` Token）**：
    - `GET /api/distributor/v1/orders`：仅查询归因到当前登录分销商（`distributor_id = currentDistributorId`）的直推订单分页列表；
    - `GET /api/distributor/v1/orders/{orderId}`：直推订单详情（校验 `distributor_id` 归属，仅返回订单基础信息、订单行与关联逆向单摘要，**不暴露完整上级链与敏感买家标识**）。
- **细分错误码（`dms-common` `ErrorCode`，已实现）**：
  - `40904 ORDER_IDEMPOTENCY_CONFLICT`（`409`）：外部订单号重复提交但核心字段与原单不一致；
  - `42206 ORDER_AMOUNT_INVALID`（`422`）：订单金额不守恒、订单行为空或可分润金额非正；
  - `42207 ORDER_STATE_INVALID`（`422`）：订单或逆向单当前状态不允许执行目标流转，或外部逆向单号跨订单归属不一致；
  - `42208 REVERSE_AMOUNT_EXCEEDED`（`422`）：退款金额超出整单或订单行剩余可退金额；
  - `42209 REVERSE_QUANTITY_EXCEEDED`（`422`）：退货数量超出订单行剩余可退数量。

## 备选方案

- **无行明细整单退款仅在 `dms-commission` 侧分摊，`dms-order` 不更新 `ord_order_item.refunded_amount`**：一旦同一订单先后发生无行明细退款和带行明细退款，订单行剩余可退额失准且易引发超退或账单漂移，故放弃。
- **`PROCESSING` 阶段按所有处理中逆向单之和预占可退额度**：若上游商城因网络异常未及时关闭废弃售后单，会阻塞后续合法售后申请进入挂起保护状态，故改为订单行锁串行化 + `REFUNDED` 终态强校验。
- **已结算订单全额退款后将主状态改为 `CLOSED`**：会抹去订单曾经完成结算的事实，导致对账与审计困惑，故保留 `SETTLED` 并以 `refunded_amount` 体现全退。
- **落单时同步调用 `dms-commission` 写入 `ord_attribution_snapshot.rule_version`**：会破坏 `dms-order` 零依赖 `dms-commission` 的单向架构边界，故一期留 `NULL`。

## 影响

- **Schema 影响**：零 DDL 变更，复用 `V1__init_schema.sql` 既有 4 张 `ord_*` 表，无需修改迁移脚本。
- **模块依赖影响**：`dms-order/pom.xml` 新增单向依赖 `dms-tenant-iam` 与 `dms-distributor`，无循环依赖，符合 `001` 架构红线。
- **公共枚举影响**：`dms-common` 的 `ErrorCode` 新增订单域 5 个细分错误码（`40904`、`42206`–`42209`）。
- **下游协作影响**：`dms-commission` 与 `dms-distributor` 消费自包含 Outbox 事件即可完成算佣、结算、冲正与晋升，无需反向依赖 `dms-order`。

## 验证方式

进入编码阶段时，需通过单元测试与集成测试覆盖以下验收场景：
1. **正向落单与快照**：金额守恒校验、0 元可分润拒单、同外部单号幂等重放与指纹冲突 `409`、非 `ACTIVE` 直推分销商拒单、归因快照完整保留 `FROZEN` 祖先节点状态；
2. **履约状态机与乱序/跳级**：`PAID -> RECEIVED` 跳级、`RECEIVED` 后迟到 `SHIPPED` 幂等忽略、签收固化 `expected_settle_at` 不受后续租户 `T+N` 修改影响、上游直推完结立即结算与有 `PROCESSING` 逆向单时挂起；
3. **逆向三态与分摊守恒**：跳过 `PROCESSING` 直达 `REFUNDED`、多笔 `PROCESSING` 并发与超额退款 `422`、无行明细整单退款尾差归属（`rem_i` 降序 + `order_item_id` 升序）后再接带行明细部分退、`CLOSED` 与 `SETTLED` 全退终态区分；
4. **挂起解除与定时结算**：最后一笔 `PROCESSING` 逆向单关闭/部分退后若已过 `T+N` 立即结算、ShedLock 跨租户定时扫描 `TenantContext` 隔离与单笔独立事务容错、`DistributionOrderSettled` 的 `netSettledAmount` 净业绩口径；
5. **只读 API 与隔离**：租户端 `order:read` 权限与跨租户隔离、分销商端仅能查看本人归因订单且不泄露上级链。
